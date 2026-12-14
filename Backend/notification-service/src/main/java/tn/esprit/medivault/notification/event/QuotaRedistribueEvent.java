package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

/**
 * medicament-service (clé quota.redistribue) : l'administrateur a approuvé une simulation de crise
 * et le quota d'une pharmacie pour un médicament a changé.
 */
public record QuotaRedistribueEvent(
        Long simulationId,
        String pharmacieId,
        Long medicamentId,
        String medicamentNom,
        int ancienQuota,
        int nouveauQuota,
        String motif,
        LocalDateTime date
) {
}
