package tn.esprit.medivault.notification.channel;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tn.esprit.medivault.notification.dto.NotificationAttachment;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Canal e-mail centralisé MediVault :
 * 1) Priorité : API HTTP Brevo ou Resend (si BREVO_API_KEY + MAIL_EXPEDITEUR sont configurés).
 * 2) Repli / local : SMTP via JavaMailSender (Mailpit en local ou SMTP réel via MAIL_HOST/MAIL_PORT).
 * Gère les pièces jointes (ex. PDF) et distingue les erreurs transitoires (retentables) des erreurs définitives.
 */
@Component
@Slf4j
public class EmailChannelDispatcher {

    private static final String EXPEDITEUR_RESEND_PAR_DEFAUT = "onboarding@resend.dev";

    private final boolean resend;
    private final String cleApi;
    private final String expediteurEmail;
    private final String expediteurNom;
    private final RestClient restClient;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final boolean smtpEnabled;
    private final String smtpFrom;

    public EmailChannelDispatcher(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            @Value("${medivault.mail.api-key:}") String cleApi,
            @Value("${medivault.mail.expediteur-email:}") String expediteurEmail,
            @Value("${medivault.mail.expediteur-nom:MediVault}") String expediteurNom,
            @Value("${medivault.mail.api-url:}") String urlApi,
            @Value("${medivault.mail.provider:brevo}") String fournisseur,
            @Value("${medivault.mail.smtp.enabled:false}") boolean smtpEnabled,
            @Value("${medivault.mail.smtp.from:MediVault <notifications@medivault.tn>}") String smtpFrom) {
        this.mailSenderProvider = mailSenderProvider;
        this.resend = "resend".equalsIgnoreCase(fournisseur == null ? "" : fournisseur.trim());
        this.cleApi = cleApi == null ? "" : cleApi.trim();
        String expediteur = expediteurEmail == null ? "" : expediteurEmail.trim();
        this.expediteurEmail = expediteur.isBlank() && resend ? EXPEDITEUR_RESEND_PAR_DEFAUT : expediteur;
        this.expediteurNom = (expediteurNom == null || expediteurNom.isBlank()) ? "MediVault" : expediteurNom.trim();
        this.smtpEnabled = smtpEnabled;
        this.smtpFrom = (smtpFrom == null || smtpFrom.isBlank()) ? "MediVault <notifications@medivault.tn>" : smtpFrom.trim();

        String url = urlApi == null || urlApi.isBlank()
                ? (resend ? "https://api.resend.com" : "https://api.brevo.com/v3")
                : urlApi.trim().replaceAll("/+$", "");
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(10000);
        this.restClient = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public boolean isApiActive() {
        return !cleApi.isBlank() && !expediteurEmail.isBlank();
    }

    public boolean isSmtpActive() {
        return smtpEnabled && mailSenderProvider.getIfAvailable() != null;
    }

    public boolean isActif() {
        return isApiActive() || isSmtpActive();
    }

    public ChannelResult envoyer(
            String destinataireEmail,
            String destinataireNom,
            String sujet,
            String html,
            String texte,
            List<NotificationAttachment> piecesJointes) {

        if (destinataireEmail == null || destinataireEmail.isBlank()) {
            return ChannelResult.echec("NONE", null, "Adresse e-mail destinataire manquante", false);
        }
        String email = destinataireEmail.trim();
        String nom = (destinataireNom == null || destinataireNom.isBlank()) ? email : destinataireNom.trim();
        List<NotificationAttachment> attachments = piecesJointes == null ? List.of() : piecesJointes;

        if (!isActif()) {
            return ChannelResult.nonConfigure("Aucun fournisseur e-mail configuré (API Brevo/Resend ou SMTP)");
        }

        ChannelResult apiResult = null;
        if (isApiActive()) {
            apiResult = envoyerParApi(email, nom, sujet, html, attachments);
            if (apiResult.succes()) {
                return apiResult;
            }
            if (!isSmtpActive()) {
                return apiResult;
            }
            log.warn("API e-mail {} indisponible ({}) — tentative de repli SMTP/Mailpit pour {}",
                    apiResult.fournisseur(), apiResult.erreur(), email);
        }

        if (isSmtpActive()) {
            ChannelResult smtpResult = envoyerParSmtp(email, sujet, html, texte, attachments);
            if (smtpResult.succes()) {
                return smtpResult;
            }
            return smtpResult;
        }
        return apiResult != null ? apiResult : ChannelResult.nonConfigure("Aucun fournisseur e-mail actif");
    }

    private ChannelResult envoyerParApi(
            String email, String nom, String sujet, String html, List<NotificationAttachment> attachments) {
        String provider = resend ? "RESEND" : "BREVO";
        try {
            if (resend) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("from", expediteurNom + " <" + expediteurEmail + ">");
                body.put("to", List.of(email));
                body.put("subject", sujet);
                body.put("html", html);
                if (!attachments.isEmpty()) {
                    List<Map<String, String>> files = attachments.stream()
                            .filter(a -> a.contenu() != null && a.contenu().length > 0)
                            .map(a -> Map.of(
                                    "filename", a.nomFichier(),
                                    "content", Base64.getEncoder().encodeToString(a.contenu())))
                            .toList();
                    if (!files.isEmpty()) {
                        body.put("attachments", files);
                    }
                }
                restClient.post().uri("/emails")
                        .header("Authorization", "Bearer " + cleApi)
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .toBodilessEntity();
            } else {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("sender", Map.of("name", expediteurNom, "email", expediteurEmail));
                body.put("to", List.of(Map.of("email", email, "name", nom)));
                body.put("subject", sujet);
                body.put("htmlContent", html);
                if (!attachments.isEmpty()) {
                    List<Map<String, String>> files = attachments.stream()
                            .filter(a -> a.contenu() != null && a.contenu().length > 0)
                            .map(a -> Map.of(
                                    "name", a.nomFichier(),
                                    "content", Base64.getEncoder().encodeToString(a.contenu())))
                            .toList();
                    if (!files.isEmpty()) {
                        body.put("attachment", files);
                    }
                }
                restClient.post().uri("/smtp/email")
                        .header("api-key", cleApi)
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .toBodilessEntity();
            }
            log.info("E-mail envoyé via {} à {}", provider, email);
            return ChannelResult.ok(provider, email);
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            boolean retentable = code >= 500 || code == 429 || code == 408;
            log.warn("E-mail {} refusé ({}) pour {}", provider, code, email);
            return ChannelResult.echec(provider, email, "HTTP " + code + " du fournisseur e-mail", retentable);
        } catch (RestClientException ex) {
            log.warn("E-mail {} injoignable pour {} : {}", provider, email, ex.getMessage());
            return ChannelResult.echec(provider, email, "Fournisseur API e-mail injoignable", true);
        }
    }

    private ChannelResult envoyerParSmtp(
            String email, String sujet, String html, String texte, List<NotificationAttachment> attachments) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            return ChannelResult.nonConfigure("JavaMailSender SMTP indisponible");
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(smtpFrom);
            helper.setTo(email);
            helper.setSubject(sujet);
            helper.setText(texte != null ? texte : "", html != null ? html : "");
            for (NotificationAttachment att : attachments) {
                if (att.contenu() != null && att.contenu().length > 0) {
                    String mime = (att.mimeType() == null || att.mimeType().isBlank())
                            ? "application/octet-stream" : att.mimeType();
                    helper.addAttachment(att.nomFichier(), new ByteArrayResource(att.contenu()), mime);
                }
            }
            sender.send(message);
            log.info("E-mail envoyé via SMTP à {}", email);
            return ChannelResult.ok("SMTP", email);
        } catch (MailAuthenticationException ex) {
            log.warn("Authentification SMTP refusée pour {}", email);
            return ChannelResult.echec("SMTP", email, "Authentification SMTP refusée", false);
        } catch (MessagingException | MailException | IllegalStateException ex) {
            log.warn("Échec SMTP vers {} : {}", email, ex.getMessage());
            return ChannelResult.echec("SMTP", email, "Erreur SMTP : " + ex.getMessage(), true);
        }
    }
}
