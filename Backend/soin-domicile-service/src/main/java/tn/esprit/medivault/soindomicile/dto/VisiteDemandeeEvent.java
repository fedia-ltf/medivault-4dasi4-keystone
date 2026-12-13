package tn.esprit.medivault.soindomicile.dto;

import java.time.LocalDateTime;

/**
 * Publié (visite.demandee) quand un patient demande un soin à domicile :
 * notification-service prévient le pharmacien de la pharmacie choisie, qui doit confirmer la demande.
 */
public record VisiteDemandeeEvent(Long visiteId, String patientId, String pharmacieId, String typeSoin,
                                  LocalDateTime date, String adresse, String dose) {
}
