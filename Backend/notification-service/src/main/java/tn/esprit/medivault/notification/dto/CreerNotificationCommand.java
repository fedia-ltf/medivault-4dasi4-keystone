package tn.esprit.medivault.notification.dto;

import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;

import java.util.List;

public record CreerNotificationCommand(
        String destinataireId,
        String destinataireRole,
        CategorieNotification categorie,
        String typeEvenement,
        String serviceSource,
        String titre,
        String message,
        PrioriteNotification priorite,
        String referenceType,
        String referenceId,
        String eventId,
        String cleIdempotenceEvenement,
        boolean notifierParEmailSiConfigure,
        boolean notifierParWhatsApp,
        boolean inclureWeb,
        String emailOverride,
        String telephoneOverride,
        List<NotificationAttachment> piecesJointes
) {
    /**
     * Constructeur rétro-compatible (13 paramètres) utilisé par les tests existants.
     * Laisse WhatsApp à false lorsque l'appelant désactive explicitement les canaux externes.
     */
    public CreerNotificationCommand(
            String destinataireId,
            String destinataireRole,
            CategorieNotification categorie,
            String typeEvenement,
            String serviceSource,
            String titre,
            String message,
            PrioriteNotification priorite,
            String referenceType,
            String referenceId,
            String eventId,
            String cleIdempotenceEvenement,
            boolean notifierParEmailSiConfigure) {
        this(destinataireId, destinataireRole, categorie, typeEvenement, serviceSource, titre, message,
                priorite, referenceType, referenceId, eventId, cleIdempotenceEvenement,
                notifierParEmailSiConfigure, notifierParEmailSiConfigure, true, null, null, List.of());
    }

    /**
     * Commande standard multi-canal (WEB, EMAIL, WHATSAPP activés selon politique et préférences).
     */
    public static CreerNotificationCommand multiCanal(
            String destinataireId,
            String destinataireRole,
            CategorieNotification categorie,
            String typeEvenement,
            String serviceSource,
            String titre,
            String message,
            PrioriteNotification priorite,
            String referenceType,
            String referenceId,
            String eventId,
            String cleIdempotenceEvenement) {
        return new CreerNotificationCommand(
                destinataireId, destinataireRole, categorie, typeEvenement, serviceSource, titre, message,
                priorite, referenceType, referenceId, eventId, cleIdempotenceEvenement,
                true, true, true, null, null, List.of());
    }
}
