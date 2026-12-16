package tn.esprit.medivault.rendezvous.messaging;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Session;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.medivault.rendezvous.event.ConsultationAjouteeEvent;
import tn.esprit.medivault.rendezvous.service.IRendezvousService;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Timestamp;
import java.time.LocalDateTime;

/**
 * Consomme l'événement ConsultationAjoutee publié par dossier-service de manière idempotente :
 * - acquiert atomiquement la clé dans evenements_consommes sur la même connexion transactionnelle JPA (avec Savepoint),
 * - garantit qu'en cas de réception simultanée de deux messages identiques, un seul exécute le traitement métier
 *   et le doublon acquitte proprement sans erreur ni envoi vers la DLQ,
 * - garantit le rollback atomique de evenements_consommes et du rendez-vous si le traitement métier échoue.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ConsultationAjouteeListener {

    private static final String SQL_INSERT_IDEMPOTENCE =
            "INSERT INTO evenements_consommes (cle_idempotence, type_evenement, date_traitement) VALUES (?, ?, ?)";

    private final IRendezvousService rendezvousService;

    @PersistenceContext
    private EntityManager entityManager;

    @RabbitListener(queues = "${medivault.rabbitmq.queues.consultation-ajoutee}")
    @Transactional
    public void onConsultationAjoutee(
            ConsultationAjouteeEvent event,
            @Header(value = AmqpHeaders.MESSAGE_ID, required = false) String messageId) {

        if (event == null || event.patientId() == null || event.medecinId() == null) {
            log.warn("Événement ConsultationAjoutee invalide ignoré : {}", event);
            return;
        }

        String cle = construireCleIdempotence(event, messageId);
        if (!tenterAcquisitionDansTransaction(cle, "ConsultationAjoutee")) {
            log.info("Événement ConsultationAjoutee déjà traité ou pris en charge (clé={}), doublon ignoré.", cle);
            return;
        }

        log.info("Événement ConsultationAjoutee reçu : cle={}, consultationId={}, patientId={}, medecinId={}",
                cle, event.consultationId(), event.patientId(), event.medecinId());
        rendezvousService.traiterConsultationAjoutee(event.consultationId(), event.patientId(), event.medecinId());
    }

    private boolean tenterAcquisitionDansTransaction(String cle, String typeEvenement) {
        Session session = entityManager.unwrap(Session.class);
        return Boolean.TRUE.equals(session.doReturningWork(conn -> {
            Savepoint sp = conn.setSavepoint("sp_idem_consultation");
            try (PreparedStatement ps = conn.prepareStatement(SQL_INSERT_IDEMPOTENCE)) {
                ps.setString(1, cle);
                ps.setString(2, typeEvenement);
                ps.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now()));
                ps.executeUpdate();
                relacherSavepoint(conn, sp);
                return true;
            } catch (SQLException ex) {
                conn.rollback(sp);
                relacherSavepoint(conn, sp);
                if (estViolationUnicite(ex)) {
                    return false;
                }
                throw new IllegalStateException("Erreur SQL lors de la vérification d'idempotence pour " + cle, ex);
            }
        }));
    }

    private boolean estViolationUnicite(SQLException ex) {
        SQLException current = ex;
        while (current != null) {
            String state = current.getSQLState();
            if (state != null && state.startsWith("23")) {
                return true;
            }
            current = current.getNextException();
        }
        return false;
    }

    private void relacherSavepoint(java.sql.Connection conn, Savepoint sp) {
        try {
            conn.releaseSavepoint(sp);
        } catch (SQLException ignored) {
            // Certains drivers SGBD ne nécessitent pas ou ignorent releaseSavepoint après rollback/commit
        }
    }

    private String construireCleIdempotence(ConsultationAjouteeEvent event, String messageId) {
        if (event.consultationId() != null) {
            return "CONSULTATION_AJOUTEE:" + event.consultationId();
        }
        if (messageId != null && !messageId.isBlank()) {
            return "MSG:" + messageId;
        }
        return "CONSULTATION_AJOUTEE:" + event.patientId() + ":" + event.medecinId() + ":" + event.date();
    }
}

