package tn.esprit.medivault.notification.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;
import tn.esprit.medivault.notification.enums.StatutEnvoiEmail;

import java.util.List;
import java.util.Map;

/**
 * Canal d'envoi e-mail centralisé (API HTTP Brevo / Resend, même convention que user-service).
 * Si les variables BREVO_API_KEY / MAIL_EXPEDITEUR ne sont pas configurées, retourne NON_CONFIGURE
 * sans bloquer la persistance ni la diffusion SSE.
 */
@Component
@Slf4j
public class EmailNotificationDispatcher {

    private static final String EXPEDITEUR_RESEND_PAR_DEFAUT = "onboarding@resend.dev";

    private final UserClient userClient;
    private final boolean resend;
    private final String cleApi;
    private final String expediteurEmail;
    private final String expediteurNom;
    private final RestClient restClient;

    public EmailNotificationDispatcher(
            UserClient userClient,
            @Value("${medivault.mail.api-key:}") String cleApi,
            @Value("${medivault.mail.expediteur-email:}") String expediteurEmail,
            @Value("${medivault.mail.expediteur-nom:MediVault}") String expediteurNom,
            @Value("${medivault.mail.api-url:}") String urlApi,
            @Value("${medivault.mail.provider:brevo}") String fournisseur) {
        this.userClient = userClient;
        this.resend = "resend".equalsIgnoreCase(fournisseur == null ? "" : fournisseur.trim());
        this.cleApi = cleApi == null ? "" : cleApi.trim();
        String expediteur = expediteurEmail == null ? "" : expediteurEmail.trim();
        this.expediteurEmail = expediteur.isBlank() && resend ? EXPEDITEUR_RESEND_PAR_DEFAUT : expediteur;
        this.expediteurNom = expediteurNom;

        String url = urlApi == null || urlApi.isBlank()
                ? (resend ? "https://api.resend.com" : "https://api.brevo.com/v3")
                : urlApi.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(8000);
        this.restClient = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public boolean isActif() {
        return !cleApi.isBlank() && !expediteurEmail.isBlank();
    }

    public StatutEnvoiEmail envoyerPourUtilisateur(String destinataireId, String sujet, String contenuTexte) {
        if (!isActif()) {
            return StatutEnvoiEmail.NON_CONFIGURE;
        }
        if (destinataireId == null || destinataireId.isBlank() || "ADMIN".equalsIgnoreCase(destinataireId)) {
            return StatutEnvoiEmail.NON_APPLICABLE;
        }
        UtilisateurSummaryResponse user = userClient.trouverParId(destinataireId);
        if (user == null || user.email() == null || user.email().isBlank()) {
            log.debug("Adresse e-mail introuvable pour {} : notification conservée en base et SSE.", destinataireId);
            return StatutEnvoiEmail.ECHEC;
        }
        String nomComplet = ((user.prenom() != null ? user.prenom() : "") + " "
                + (user.nom() != null ? user.nom() : "")).trim();
        if (nomComplet.isBlank()) {
            nomComplet = destinataireId;
        }
        String html = "<p>Bonjour " + echapperHtml(nomComplet) + ",</p>"
                + "<p>" + echapperHtml(contenuTexte) + "</p>"
                + "<p>— Équipe MediVault</p>";
        try {
            if (resend) {
                restClient.post().uri("/emails")
                        .header("Authorization", "Bearer " + cleApi)
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of(
                                "from", expediteurNom + " <" + expediteurEmail + ">",
                                "to", List.of(user.email()),
                                "subject", sujet,
                                "html", html))
                        .retrieve().toBodilessEntity();
            } else {
                restClient.post().uri("/smtp/email")
                        .header("api-key", cleApi)
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of(
                                "sender", Map.of("name", expediteurNom, "email", expediteurEmail),
                                "to", List.of(Map.of("email", user.email(), "name", nomComplet)),
                                "subject", sujet,
                                "htmlContent", html))
                        .retrieve().toBodilessEntity();
            }
            log.info("E-mail de notification envoyé à {} ({})", destinataireId, user.email());
            return StatutEnvoiEmail.ENVOYE;
        } catch (RestClientException ex) {
            log.warn("Échec d'envoi e-mail vers {} ({}) : {}", destinataireId, user.email(), ex.getMessage());
            return StatutEnvoiEmail.ECHEC;
        }
    }

    private String echapperHtml(String texte) {
        if (texte == null) {
            return "";
        }
        return texte.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
