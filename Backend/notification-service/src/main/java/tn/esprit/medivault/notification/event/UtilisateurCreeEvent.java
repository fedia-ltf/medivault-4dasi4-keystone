package tn.esprit.medivault.notification.event;

public record UtilisateurCreeEvent(
        String utilisateurId,
        String role,
        String nom,
        String prenom
) {
}
