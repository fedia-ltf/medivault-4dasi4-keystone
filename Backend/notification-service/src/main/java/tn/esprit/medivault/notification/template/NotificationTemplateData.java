package tn.esprit.medivault.notification.template;

/**
 * Données d'entrée standardisées pour le rendu des templates E-mail et WhatsApp.
 */
public record NotificationTemplateData(
        String typeEvenement,
        String destinataireNom,
        String destinataireRole,
        String titre,
        String message,
        String referenceType,
        String referenceId
) {
}
