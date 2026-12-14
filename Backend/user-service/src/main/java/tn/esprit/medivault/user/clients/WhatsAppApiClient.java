package tn.esprit.medivault.user.clients;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tn.esprit.medivault.user.exceptions.EmailIndisponibleException;

import java.util.Map;

/**
 * Envoi d'un message WhatsApp pour le « mot de passe oublié » par WhatsApp.
 * Passerelle : OpenWA (https://github.com/rmyndharis/OpenWA), la même que soin-domicile-service
 * (conteneur « openwa » du docker-compose, port 2785) : un seul WhatsApp relié pour tout MediVault.
 *   POST {url}/api/sessions/{session}/messages/send-text   { chatId, text }   en-tête X-API-Key
 * La clé et la session viennent des variables OPENWA_API_KEY et OPENWA_SESSION (fichier .env, jamais dans le code).
 * Sans clé ou sans session, le client est inactif et la demande retombe sur l'e-mail.
 */
@Component
@Slf4j
public class WhatsAppApiClient {

    private final String cleApi;
    private final String session;
    private final RestClient restClient;

    public WhatsAppApiClient(@Value("${medivault.whatsapp.openwa.api-key:}") String cleApi,
                             @Value("${medivault.whatsapp.openwa.session:}") String session,
                             @Value("${medivault.whatsapp.openwa.url:http://localhost:2785}") String urlApi) {
        this.cleApi = cleApi == null ? "" : cleApi.trim();
        this.session = session == null ? "" : session.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(15000);
        this.restClient = RestClient.builder().baseUrl(urlApi.trim().replaceAll("/+$", "")).requestFactory(factory).build();
    }

    public boolean isActif() {
        return !cleApi.isBlank() && !session.isBlank();
    }

    /** Envoie un message texte au numéro (format international : +216XXXXXXXX). Lève EmailIndisponibleException en cas de refus. */
    public void envoyer(String numero, String texte) {
        // une discussion privée WhatsApp s'identifie par « <numéro sans + ni espaces>@c.us »
        String chatId = numero.replaceAll("\\D", "") + "@c.us";
        try {
            restClient.post().uri("/api/sessions/{session}/messages/send-text", session)
                    .header("X-API-Key", cleApi)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(Map.of("chatId", chatId, "text", texte))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            throw new EmailIndisponibleException("WhatsApp (OpenWA) a refusé ou n'a pas répondu : " + e.getMessage(), e);
        }
    }
}
