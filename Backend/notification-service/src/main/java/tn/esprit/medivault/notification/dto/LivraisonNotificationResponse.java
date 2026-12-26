package tn.esprit.medivault.notification.dto;

import tn.esprit.medivault.notification.entity.LivraisonNotification;
import tn.esprit.medivault.notification.enums.CanalNotification;
import tn.esprit.medivault.notification.enums.StatutLivraison;

import java.time.LocalDateTime;

public record LivraisonNotificationResponse(
        Long id,
        Long notificationId,
        CanalNotification canal,
        String destinataireCible,
        StatutLivraison statut,
        String fournisseur,
        int tentatives,
        int maxTentatives,
        LocalDateTime prochaineTentative,
        LocalDateTime dateDerniereTentative,
        LocalDateTime dateEnvoi,
        String derniereErreur
) {
    public static LivraisonNotificationResponse from(LivraisonNotification l) {
        return new LivraisonNotificationResponse(
                l.getId(),
                l.getNotification() != null ? l.getNotification().getId() : null,
                l.getCanal(),
                l.getDestinataireCible(),
                l.getStatut(),
                l.getFournisseur(),
                l.getTentatives(),
                l.getMaxTentatives(),
                l.getProchaineTentative(),
                l.getDateDerniereTentative(),
                l.getDateEnvoi(),
                l.getDerniereErreur()
        );
    }
}
