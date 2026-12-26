package tn.esprit.medivault.notification.event;

/**
 * Événement confidentiel émis par user-service (utilisateur.reinitialisation-mot-de-passe).
 * Le lien secret ne doit jamais être persisté en base ni diffusé en SSE/frontend.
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
