package tn.esprit.medivault.user.dto;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé utilisateur.statut.modifie) quand l'administrateur
 * active ou désactive un compte. medicament-service : une pharmacie désactivée -> proposition de redistribution
 * de ses quotas dans le simulateur de crise.
 */
public record UtilisateurStatutModifieEvent(
        String utilisateurId,
        String role,
        boolean actif,
        String nom
) {
}
