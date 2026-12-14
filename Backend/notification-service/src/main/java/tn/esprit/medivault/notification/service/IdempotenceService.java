package tn.esprit.medivault.notification.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Session;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Timestamp;
import java.time.LocalDateTime;

/**
 * Service d'acquisition atomique de clé d'idempotence dans la transaction JPA courante.
 * Utilise un Savepoint JDBC pour éviter qu'une violation d'unicité concurrente ne marque
 * la session Hibernate rollback-only : le doublon est ignoré et acquitté proprement sans DLQ.
 */
@Service
@Slf4j
public class IdempotenceService {

    private static final String SQL_INSERT_IDEMPOTENCE =
            "INSERT INTO evenements_consommes (cle_idempotence, type_evenement, date_traitement) VALUES (?, ?, ?)";

    @PersistenceContext
    private EntityManager entityManager;

    public boolean tenterAcquisitionDansTransaction(String cleIdempotence, String typeEvenement) {
        Session session = entityManager.unwrap(Session.class);
        return Boolean.TRUE.equals(session.doReturningWork(conn -> {
            Savepoint sp = conn.setSavepoint("sp_idem_notif");
            try (PreparedStatement ps = conn.prepareStatement(SQL_INSERT_IDEMPOTENCE)) {
                ps.setString(1, cleIdempotence);
                ps.setString(2, typeEvenement);
                ps.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now()));
                ps.executeUpdate();
                relacherSavepoint(conn, sp);
                return true;
            } catch (SQLException ex) {
                conn.rollback(sp);
                relacherSavepoint(conn, sp);
                if (estViolationUnicite(ex)) {
                    log.debug("Clé d'idempotence déjà acquise : {}", cleIdempotence);
                    return false;
                }
                throw new IllegalStateException("Erreur SQL lors de la vérification d'idempotence pour " + cleIdempotence, ex);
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

    private void relacherSavepoint(Connection conn, Savepoint sp) {
        try {
            conn.releaseSavepoint(sp);
        } catch (SQLException ignored) {
            // Certains drivers SGBD ignorent releaseSavepoint après rollback/commit
        }
    }
}
