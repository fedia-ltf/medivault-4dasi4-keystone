package tn.esprit.medivault.soindomicile.dto;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Publié (plan.suivi.cree) quand un médecin prescrit un suivi à domicile :
 * notification-service prévient le patient et la pharmacie choisie.
 */
public record PlanSuiviCreeEvent(Long planId, String patientId, String medecinId, String pharmacieId,
                                 String typeSoin, String frequence, LocalDate dateDebut, LocalDate dateFin,
                                 LocalTime heureVisite, String adresse, int nombreVisites) {
}
