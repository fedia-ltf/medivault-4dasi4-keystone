package tn.esprit.medivault.notification.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.medivault.notification.config.NotificationChannelProperties;
import tn.esprit.medivault.notification.entity.PreferenceNotification;
import tn.esprit.medivault.notification.repository.PreferenceNotificationRepository;

import java.util.Optional;

/**
 * Résout les canaux effectivement actifs pour un destinataire et un type d'événement :
 * 1) Préférence utilisateur spécifique à l'événement
 * 2) Préférence utilisateur globale ("*")
 * 3) Configuration système de l'événement (medivault.canaux.evenements.*)
 * 4) Configuration système par défaut (WEB=true, EMAIL=true, WHATSAPP=true)
 * Respecte en priorité le consentement WhatsApp de l'utilisateur.
 */
@Service
@RequiredArgsConstructor
public class ChannelPolicyService {

    public record ResolutionCanaux(boolean web, boolean email, boolean whatsapp) {
    }

    private final PreferenceNotificationRepository preferenceRepository;
    private final NotificationChannelProperties properties;

    @Transactional(readOnly = true)
    public ResolutionCanaux resoudre(
            String destinataireId,
            String typeEvenement,
            boolean cmdInclureWeb,
            boolean cmdEmail,
            boolean cmdWhatsapp) {

        if ("ADMIN".equalsIgnoreCase(destinataireId)) {
            return new ResolutionCanaux(cmdInclureWeb, false, false);
        }

        boolean sysWeb = properties.isWebParDefaut();
        boolean sysEmail = properties.isEmailParDefaut();
        boolean sysWhatsapp = properties.isWhatsappParDefaut();

        NotificationChannelProperties.EventChannelConfig cfg = properties.getEvenements() != null
                ? properties.getEvenements().get(typeEvenement)
                : null;
        if (cfg != null) {
            if (cfg.getWeb() != null) sysWeb = cfg.getWeb();
            if (cfg.getEmail() != null) sysEmail = cfg.getEmail();
            if (cfg.getWhatsapp() != null) sysWhatsapp = cfg.getWhatsapp();
        }

        boolean web = cmdInclureWeb && sysWeb;
        boolean email = cmdEmail && sysEmail;
        boolean whatsapp = cmdWhatsapp && sysWhatsapp;

        if (destinataireId == null || destinataireId.isBlank()) {
            return new ResolutionCanaux(web, email, whatsapp);
        }

        Optional<PreferenceNotification> prefGlobal = preferenceRepository
                .findByUtilisateurIdAndTypeEvenement(destinataireId, PreferenceNotification.EVENEMENT_GLOBAL);
        Optional<PreferenceNotification> prefEvent = preferenceRepository
                .findByUtilisateurIdAndTypeEvenement(destinataireId, typeEvenement);

        if (prefGlobal.isPresent()) {
            PreferenceNotification g = prefGlobal.get();
            web = web && g.isWebActif();
            email = email && g.isEmailActif();
            whatsapp = whatsapp && g.isWhatsappActif() && g.isConsentementWhatsapp();
        }
        if (prefEvent.isPresent()) {
            PreferenceNotification e = prefEvent.get();
            web = cmdInclureWeb && e.isWebActif();
            email = cmdEmail && e.isEmailActif();
            boolean consentementGlobal = prefGlobal.map(PreferenceNotification::isConsentementWhatsapp).orElse(true);
            whatsapp = cmdWhatsapp && e.isWhatsappActif() && e.isConsentementWhatsapp() && consentementGlobal;
        }
        return new ResolutionCanaux(web, email, whatsapp);
    }
}
