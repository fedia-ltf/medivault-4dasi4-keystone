package tn.esprit.medivault.notification.dto;

import tn.esprit.medivault.notification.entity.PreferenceNotification;

import java.time.LocalDateTime;

public record PreferenceNotificationResponse(
        Long id,
        String utilisateurId,
        String typeEvenement,
        boolean webActif,
        boolean emailActif,
        boolean whatsappActif,
        boolean consentementWhatsapp,
        LocalDateTime dateMiseAJour
) {
    public static PreferenceNotificationResponse from(PreferenceNotification p) {
        return new PreferenceNotificationResponse(
                p.getId(),
                p.getUtilisateurId(),
                p.getTypeEvenement(),
                p.isWebActif(),
                p.isEmailActif(),
                p.isWhatsappActif(),
                p.isConsentementWhatsapp(),
                p.getDateMiseAJour()
        );
    }
}
