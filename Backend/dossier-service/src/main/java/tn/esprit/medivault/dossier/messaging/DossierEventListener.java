package tn.esprit.medivault.dossier.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.dossier.config.RabbitConfig;
import tn.esprit.medivault.dossier.entities.TypeLien;
import tn.esprit.medivault.dossier.messaging.events.*;
import tn.esprit.medivault.dossier.services.DossierService;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
public class DossierEventListener {

    private final DossierService dossierService;

    @RabbitListener(queues = RabbitConfig.QUEUE_UTILISATEUR_CREE)
    public void onUtilisateurCree(UtilisateurCree event) {
        log.info("Événement UtilisateurCree reçu : utilisateurId={}, role={}, nom={}, prenom={}",
                event.utilisateurId(), event.role(), event.nom(), event.prenom());
        if (event.role() != null && "PATIENT".equalsIgnoreCase(event.role().trim())) {
            dossierService.creerDossierVide(event.utilisateurId());
            log.info("Dossier médical initialisé pour le patient : {}", event.utilisateurId());
        } else {
            log.info("Événement UtilisateurCree ignoré pour le rôle non-patient : {}", event.role());
        }
    }

    @RabbitListener(queues = RabbitConfig.QUEUE_RENDEZVOUS_CONFIRME)
    public void onRendezVousConfirme(RendezVousConfirme event) {
        log.info("Événement RendezVousConfirme reçu : rendezVousId={}, patientId={}, professionnelId={}, type={}",
                event.rendezVousId(), event.patientId(), event.professionnelId(), event.typeProfessionnel());
        dossierService.accorderAcces(event.patientId(), event.professionnelId());
        log.info("Accès ACTIF accordé au professionnel {} sur le dossier du patient {}",
                event.professionnelId(), event.patientId());
    }

    @RabbitListener(queues = RabbitConfig.QUEUE_RENDEZVOUS_ANNULE)
    public void onRendezVousAnnule(RendezVousAnnule event) {
        log.info("Événement RendezVousAnnule reçu : rendezVousId={}, patientId={}, professionnelId={}, type={}",
                event.rendezVousId(), event.patientId(), event.professionnelId(), event.typeProfessionnel());
        dossierService.retirerAccesParPatient(event.patientId(), event.professionnelId());
        log.info("Accès RETIRE pour le professionnel {} sur le dossier du patient {}",
                event.professionnelId(), event.patientId());
    }

    @RabbitListener(queues = RabbitConfig.QUEUE_ORDONNANCE_CREEE)
    public void onOrdonnanceCreee(OrdonnanceCreee event) {
        log.info("Événement OrdonnanceCreee reçu : ordonnanceId={}, code={}, patientId={}, medecinId={}, dateEmission={}",
                event.ordonnanceId(), event.code(), event.patientId(), event.medecinId(), event.dateEmission());
        // L'ordonnance n'entre dans le dossier médical que lorsque la pharmacie la valide ou la délivre
        // (événement ordonnance.statut.modifie, voir onOrdonnanceStatutModifie).
        log.info("Ordonnance {} en attente de validation par la pharmacie : pas encore ajoutée au dossier du patient {}",
                event.code(), event.patientId());
    }

    @RabbitListener(queues = RabbitConfig.QUEUE_RESULTAT_DISPONIBLE)
    public void onResultatDisponible(ResultatDisponible event) {
        log.info("Événement ResultatDisponible reçu : analyseId={}, patientId={}, medecinId={}, laboratoireId={}, typeAnalyse={}, date={}",
                event.analyseId(), event.patientId(), event.medecinId(), event.laboratoireId(), event.typeAnalyse(), event.date());
        String libelle = "Résultat " + event.typeAnalyse();
        dossierService.ajouterLien(
                event.patientId(),
                TypeLien.RESULTAT_ANALYSE,
                event.analyseId(),
                event.date(),
                event.laboratoireId(),
                libelle
        );
        log.info("Lien RESULTAT_ANALYSE ajouté au dossier du patient {} pour l'analyse {}",
                event.patientId(), event.analyseId());
    }

    @RabbitListener(queues = RabbitConfig.QUEUE_SOIN_REALISE)
    public void onSoinRealise(SoinRealise event) {
        log.info("Événement SoinRealise reçu : visiteId={}, patientId={}, typeSoin={}, dateRapport={}",
                event.visiteId(), event.patientId(), event.typeSoin(), event.dateRapport());
        String libelle = "Soin " + event.typeSoin();
        dossierService.ajouterLien(
                event.patientId(),
                TypeLien.SOIN,
                event.visiteId(),
                event.dateRapport(),
                null,
                libelle
        );
        log.info("Lien SOIN ajouté au dossier du patient {} pour la visite {}",
                event.patientId(), event.visiteId());
    }

    /** La pharmacie a validé ou délivré l'ordonnance : elle est ajoutée au dossier médical du patient (ou mise à jour) avec son statut. */
    @RabbitListener(queues = RabbitConfig.QUEUE_ORDONNANCE_STATUT)
    public void onOrdonnanceStatutModifie(OrdonnanceStatutModifie event) {
        log.info("Événement OrdonnanceStatutModifie reçu : ordonnanceId={}, code={}, patientId={}, statut={}",
                event.ordonnanceId(), event.code(), event.patientId(), event.statut());
        if (event.patientId() == null || event.code() == null) {
            log.warn("OrdonnanceStatutModifie ignoré : patient ou code absent");
            return;
        }
        LocalDateTime date = event.date() != null ? event.date() : LocalDateTime.now();
        dossierService.enregistrerOrdonnance(event.patientId(), versLong(event.ordonnanceId()), event.code(),
                date, event.medecinId(), event.statut(), true);
        log.info("Ordonnance {} du patient {} : statut {} enregistré dans le dossier",
                event.code(), event.patientId(), event.statut());
    }

    /** Le médecin a annulé l'ordonnance : elle apparaît (ou passe) ANNULEE dans le dossier médical du patient. */
    @RabbitListener(queues = RabbitConfig.QUEUE_ORDONNANCE_ANNULEE)
    public void onOrdonnanceAnnulee(OrdonnanceAnnulee event) {
        log.info("Événement OrdonnanceAnnulee reçu : ordonnanceId={}, code={}, patientId={}, motif={}",
                event.ordonnanceId(), event.code(), event.patientId(), event.motif());
        if (event.patientId() == null || event.code() == null) {
            log.warn("OrdonnanceAnnulee ignoré : patient ou code absent");
            return;
        }
        LocalDateTime date = event.date() != null ? event.date() : LocalDateTime.now();
        dossierService.enregistrerOrdonnance(event.patientId(), versLong(event.ordonnanceId()), event.code(),
                date, event.medecinId(), "ANNULEE", true);
        log.info("Ordonnance {} du patient {} marquée ANNULEE dans le dossier", event.code(), event.patientId());
    }

    private static Long versLong(String valeur) {
        try {
            return valeur == null ? null : Long.valueOf(valeur.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
