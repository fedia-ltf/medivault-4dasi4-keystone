package tn.esprit.medivault.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tn.esprit.medivault.notification.channel.ChannelResult;
import tn.esprit.medivault.notification.channel.EmailChannelDispatcher;
import tn.esprit.medivault.notification.channel.WhatsAppChannelDispatcher;
import tn.esprit.medivault.notification.template.EmailTemplateRenderer;
import tn.esprit.medivault.notification.template.WhatsAppTemplateRenderer;

import java.util.List;

/**
 * Service dédié aux notifications confidentielles (ex. lien de réinitialisation de mot de passe).
 * GARANTIE SÉCURITÉ : aucun enregistrement dans l'historique notifications, aucune diffusion frontend/SSE.
 * Utilise uniquement le canal demandé (EMAIL : Brevo/Resend priorité puis SMTP/Mailpit, ou WHATSAPP : OpenWA/CallMeBot).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ConfidentialNotificationService {

    private final EmailChannelDispatcher emailDispatcher;
    private final WhatsAppChannelDispatcher whatsAppDispatcher;
    private final EmailTemplateRenderer emailTemplateRenderer;
    private final WhatsAppTemplateRenderer whatsAppTemplateRenderer;

    public ChannelResult envoyerLienReinitialisation(
            String canalDemande,
            String email,
            String telephone,
            String prenom,
            String lienReset,
            long dureeMinutes) {

        boolean wantWhatsApp = "WHATSAPP".equalsIgnoreCase(canalDemande);
        if (wantWhatsApp) {
            String message = whatsAppTemplateRenderer.rendreReinitialisationMotDePasse(prenom, lienReset, dureeMinutes);
            ChannelResult res = whatsAppDispatcher.envoyer(telephone, message, List.of());
            log.info("Envoi confidentiel réinitialisation mot de passe (WHATSAPP) : succes={}, fournisseur={}",
                    res.succes(), res.fournisseur());
            return res;
        }

        EmailTemplateRenderer.RenderedEmail rendered =
                emailTemplateRenderer.rendreReinitialisationMotDePasse(prenom, lienReset, dureeMinutes);
        ChannelResult res = emailDispatcher.envoyer(email, prenom, rendered.sujet(), rendered.html(), rendered.texte(), List.of());
        log.info("Envoi confidentiel réinitialisation mot de passe (EMAIL) : succes={}, fournisseur={}",
                res.succes(), res.fournisseur());
        return res;
    }
}
