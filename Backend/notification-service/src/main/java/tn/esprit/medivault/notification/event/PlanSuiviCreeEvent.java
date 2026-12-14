package tn.esprit.medivault.notification.event;

import java.time.LocalDate;
import java.time.LocalTime;

/** Publié par soin-domicile-service (plan.suivi.cree) quand un médecin prescrit un suivi à domicile. */
public record PlanSuiviCreeEvent(
        Long planId,
        String patientId,
        String medecinId,
        String pharmacieId,
        String typeSoin,
        String frequence,
        LocalDate dateDebut,
        LocalDate dateFin,
        LocalTime heureVisite,
        String adresse,
        int nombreVisites
) {
}
