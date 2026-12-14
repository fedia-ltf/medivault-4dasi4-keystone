package tn.esprit.medivault.soindomicile.notifications;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Passerelle WhatsApp auto-hébergée OpenWA (https://github.com/rmyndharis/OpenWA).
 * Authentification par clé d'API (en-tête X-API-Key) ; une session = un compte WhatsApp relié par QR code.
 *   POST {url}/api/sessions/{session}/messages/send-text      { chatId, text }
 *   POST {url}/api/sessions/{session}/messages/send-document  { chatId, base64, mimetype, filename, caption }
 * La clé et la session viennent des variables d'environnement OPENWA_API_KEY et OPENWA_SESSION (jamais du code).
 */
@Component
@Slf4j
public class OpenWaClient {

    private final String url;
    private final String apiKey;
    private final String session;
    private final RestClient restClient;

    public OpenWaClient(@Value("${medivault.whatsapp.openwa.url:http://localhost:2785}") String url,
                        @Value("${medivault.whatsapp.openwa.api-key:}") String apiKey,
                        @Value("${medivault.whatsapp.openwa.session:}") String session) {
        this.url = url == null ? "" : url.trim().replaceAll("/+$", "");
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.session = session == null ? "" : session.trim();
        SimpleClientHttpRequestFactory delais = new SimpleClientHttpRequestFactory();
        delais.setConnectTimeout(3000);   // l'affectation ne doit pas rester bloquée si OpenWA est arrêté
        delais.setReadTimeout(20000);     // l'envoi d'un document peut prendre quelques secondes
        this.restClient = RestClient.builder().requestFactory(delais).build();
    }

    /** Vrai si la clé d'API et la session OpenWA sont configurées. */
    public boolean estConfigure() {
        return !apiKey.isEmpty() && !session.isEmpty() && !url.isEmpty();
    }

    /** Envoie un texte au numéro (chiffres avec indicatif, ex. 21622145870). */
    public boolean envoyerTexte(String numero, String texte) {
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("chatId", chatId(numero));
        corps.put("text", texte.length() > 4096 ? texte.substring(0, 4096) : texte);
        return envoyer("send-text", corps, numero);
    }

    /** Envoie un PDF en pièce jointe WhatsApp. */
    public boolean envoyerDocument(String numero, byte[] pdf, String nomFichier, String legende) {
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("chatId", chatId(numero));
        corps.put("base64", Base64.getEncoder().encodeToString(pdf));
        corps.put("mimetype", "application/pdf");
        corps.put("filename", nomFichier);
        if (legende != null) corps.put("caption", legende.length() > 1024 ? legende.substring(0, 1024) : legende);
        return envoyer("send-document", corps, numero);
    }

    private boolean envoyer(String route, Map<String, Object> corps, String numero) {
        if (!estConfigure()) return false;
        try {
            restClient.post()
                    .uri(url + "/api/sessions/{session}/messages/" + route, session)
                    .header("X-API-Key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(corps)
                    .retrieve()
                    .toBodilessEntity();
            log.info("OpenWA {} accepté pour +{}", route, numero);
            return true;
        } catch (RestClientResponseException e) {
            log.warn("OpenWA {} refusé ({}) pour +{} : {}", route, e.getStatusCode().value(), numero,
                    resume(e.getResponseBodyAsString()));
            return false;
        } catch (Exception e) {
            log.warn("OpenWA injoignable ({}) pour {} : {}", url, route, e.getMessage());
            return false;
        }
    }

    private static String chatId(String numero) {
        return numero + "@c.us";
    }

    private static String resume(String texte) {
        if (texte == null) return "";
        String t = texte.replaceAll("\\s+", " ").trim();
        return t.length() > 200 ? t.substring(0, 200) + "…" : t;
    }
}
