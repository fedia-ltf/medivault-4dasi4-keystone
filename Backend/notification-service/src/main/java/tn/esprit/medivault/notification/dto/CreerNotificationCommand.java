package tn.esprit.medivault.notification.dto;

import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;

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
        boolean notifierParEmailSiConfigure
) {
}
