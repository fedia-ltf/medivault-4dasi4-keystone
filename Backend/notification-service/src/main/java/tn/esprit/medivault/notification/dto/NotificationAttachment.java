package tn.esprit.medivault.notification.dto;

/**
 * Pièce jointe en mémoire (ex. PDF ordonnance ou fiche de soin) transmise par e-mail ou WhatsApp.
 */
public record NotificationAttachment(
        String nomFichier,
        String mimeType,
        byte[] contenu
) {
}
