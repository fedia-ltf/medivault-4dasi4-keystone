package tn.esprit.medivault.medicament.events;

import java.time.LocalDateTime;

// Événement publié quand l'administrateur approuve une simulation de crise : le quota d'une pharmacie
// a changé (clé quota.redistribue). notification-service prévient le pharmacien concerné.
public record QuotaRedistribue(Long simulationId, String pharmacieId, Long medicamentId, String medicamentNom,
                               int ancienQuota, int nouveauQuota, String motif, LocalDateTime date) {
}
