package tn.esprit.medivault.soindomicile.dto;

import java.time.LocalDateTime;

/**
 * Publié (visite.infirmier.affecte) quand le pharmacien confirme une visite et lui affecte un infirmier :
 * notification-service prévient le patient (et le médecin si la visite vient d'un suivi qu'il a prescrit).
 */
public record InfirmierAffecteEvent(Long visiteId, String patientId, String medecinId, String pharmacieId,
                                    String typeSoin, LocalDateTime date, String adresse,
                                    String infirmierNom, String infirmierTelephone) {
}
