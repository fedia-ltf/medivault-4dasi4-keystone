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
 * Envoi d'un message WhatsApp par WAHA (WhatsApp HTTP API) pour le « mot de passe oublié » par WhatsApp.
 * WAHA tourne en local dans Docker (service « waha » du docker-compose, port 3000) : pas de compte ni d'abonnement.
 * On le relie une fois à un téléphone en scannant le QR code du tableau de bord (http://localhost:3000/dashboard),
 * puis les messages partent depuis ce numéro WhatsApp vers n'importe quel numéro.
 * La clé de l'API (WAHA_API_KEY) reste hors du code : variable d'environnement ou secrets.properties (ignoré par Git).
 * Sans clé, le client est inactif et la demande retombe sur l'e-mail.
 */
@Component
@Slf4j
public class WhatsAppApiClient {

    private final String cleApi;
    private final String session;
    private final RestClient restClient;

    public WhatsAppApiClient(@Value("${medivault.whatsapp.api-key:}") String cleApi,
                             @Value("${medivault.whatsapp.session:default}") String session,
                             @Value("${medivault.whatsapp.api-url:http://localhost:3000}") String urlApi) {
        this.cleApi = cleApi == null ? "" : cleApi.trim();
        this.session = session == null || session.isBlank() ? "default" : session.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(15000);
        this.restClient = RestClient.builder().baseUrl(urlApi).requestFactory(factory).build();
    }

    public boolean isActif() {
        return !cleApi.isBlank();
    }

    /** Envoie un message texte au numéro (format international : +216XXXXXXXX). Lève EmailIndisponibleException en cas de refus. */
    public void envoyer(String numero, String texte) {
        // WAHA identifie une discussion privée par « <numéro sans + ni espaces>@c.us »
        String chatId = numero.replaceAll("\\D", "") + "@c.us";
        try {
            restClient.post().uri("/api/sendText")
                    .header("X-Api-Key", cleApi)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(Map.of("session", session, "chatId", chatId, "text", texte))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            throw new EmailIndisponibleException("WhatsApp (WAHA) a refusé ou n'a pas répondu : " + e.getMessage(), e);
        }
    }
}
