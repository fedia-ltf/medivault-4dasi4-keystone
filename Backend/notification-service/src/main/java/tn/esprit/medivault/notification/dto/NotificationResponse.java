package tn.esprit.medivault.notification.dto;

import tn.esprit.medivault.notification.entity.Notification;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;
import tn.esprit.medivault.notification.enums.StatutEnvoiEmail;
import tn.esprit.medivault.notification.enums.StatutLivraison;

import java.time.LocalDateTime;

public record NotificationResponse(
        Long id,
        String destinataireId,
        String destinataireRole,
        CategorieNotification categorie,
        String typeEvenement,
        String serviceSource,
        String titre,
        String message,
        PrioriteNotification priorite,
        boolean lue,
        LocalDateTime dateCreation,
        LocalDateTime dateLecture,
        String referenceType,
        String referenceId,
        String eventId,
        StatutEnvoiEmail statutEmail,
        StatutLivraison statutWeb,
        StatutLivraison statutEmailCanal,
        StatutLivraison statutWhatsapp
) {
    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(
                n.getId(),
                n.getDestinataireId(),
                n.getDestinataireRole(),
                n.getCategorie(),
                n.getTypeEvenement(),
                n.getServiceSource(),
                n.getTitre(),
                n.getMessage(),
                n.getPriorite(),
                n.isLue(),
                n.getDateCreation(),
                n.getDateLecture(),
                n.getReferenceType(),
                n.getReferenceId(),
                n.getEventId(),
                n.getStatutEmail(),
                n.getStatutWeb(),
                n.getStatutEmailCanal(),
                n.getStatutWhatsapp()
        );
    }
}
