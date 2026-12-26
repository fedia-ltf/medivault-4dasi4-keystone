package tn.esprit.medivault.user.dto;

/**
 * Événement confidentiel (utilisateur.reinitialisation-mot-de-passe) consommé uniquement
 * par ConfidentialNotificationService dans notification-service (jamais historisé ni diffusé SSE).
 */
public record ReinitialisationMotDePasseEvent(
        String utilisateurId,
        String email,
        String telephone,
        String prenom,
        String canal,
        String lienReinitialisation,
        long dureeMinutes
) {
}
