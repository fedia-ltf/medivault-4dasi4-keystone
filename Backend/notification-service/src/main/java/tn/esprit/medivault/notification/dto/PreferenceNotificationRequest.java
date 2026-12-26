package tn.esprit.medivault.notification.dto;

import jakarta.validation.constraints.NotBlank;

public record PreferenceNotificationRequest(
        @NotBlank(message = "Le type d'événement est requis ('*' pour la préférence globale)")
        String typeEvenement,
        boolean webActif,
        boolean emailActif,
        boolean whatsappActif,
        Boolean consentementWhatsapp
) {
}
