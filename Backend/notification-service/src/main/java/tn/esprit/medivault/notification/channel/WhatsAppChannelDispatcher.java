package tn.esprit.medivault.notification.channel;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tn.esprit.medivault.notification.dto.NotificationAttachment;
import tn.esprit.medivault.notification.template.PhoneNumberUtils;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Canal WhatsApp centralisé MediVault :
 * 1) Priorité : passerelle auto-hébergée OpenWA (texte + documents PDF).
 * 2) Repli optionnel : CallMeBot (texte uniquement, si CALLMEBOT_API_KEY est configurée).
 * Ne journalise jamais la clé d'API ni les URL contenant un secret.
 */
@Component
@Slf4j
public class WhatsAppChannelDispatcher {

    private static final String API_CALLMEBOT = "https://api.callmebot.com/whatsapp.php";

    private final String openWaUrl;
    private final String openWaApiKey;
    private final String openWaSession;
    private final String callMeBotApiKey;
    private final RestClient restClient;

    public WhatsAppChannelDispatcher(
            @Value("${medivault.whatsapp.openwa.url:http://localhost:2785}") String openWaUrl,
            @Value("${medivault.whatsapp.openwa.api-key:}") String openWaApiKey,
            @Value("${medivault.whatsapp.openwa.session:}") String openWaSession,
            @Value("${medivault.whatsapp.callmebot.apikey:}") String callMeBotApiKey) {
        this.openWaUrl = openWaUrl == null ? "" : openWaUrl.trim().replaceAll("/+$", "");
        this.openWaApiKey = openWaApiKey == null ? "" : openWaApiKey.trim();
        this.openWaSession = openWaSession == null ? "" : openWaSession.trim();
        this.callMeBotApiKey = callMeBotApiKey == null ? "" : callMeBotApiKey.trim();

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(20000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public boolean isOpenWaActif() {
        return !openWaUrl.isBlank() && !openWaApiKey.isBlank() && !openWaSession.isBlank();
    }

    public boolean isCallMeBotActif() {
        return !callMeBotApiKey.isBlank();
    }

    public boolean isActif() {
        return isOpenWaActif() || isCallMeBotActif();
    }

    public ChannelResult envoyer(String telephoneBrut, String texte, List<NotificationAttachment> piecesJointes) {
        String numero = PhoneNumberUtils.normaliserChiffres(telephoneBrut);
        if (numero == null) {
            return ChannelResult.echec("NONE", null, "Numéro WhatsApp absent ou invalide", false);
        }
        String cible = "+" + numero;
        if (!isActif()) {
            return ChannelResult.nonConfigure("Aucun fournisseur WhatsApp configuré (OpenWA ou CallMeBot)");
        }

        List<NotificationAttachment> attachments = piecesJointes == null ? List.of() : piecesJointes;
        if (isOpenWaActif()) {
            ChannelResult resTexte = envoyerOpenWaTexte(numero, cible, texte);
            if (!resTexte.succes()) {
                if (isCallMeBotActif()) {
                    log.warn("OpenWA en échec pour {} — repli CallMeBot", PhoneNumberUtils.masquer(numero));
                    return envoyerCallMeBot(numero, cible, texte);
                }
                return resTexte;
            }
            for (NotificationAttachment att : attachments) {
                if (att.contenu() != null && att.contenu().length > 0) {
                    ChannelResult resDoc = envoyerOpenWaDocument(numero, cible, att);
                    if (!resDoc.succes()) {
                        return resDoc;
                    }
                }
            }
            return resTexte;
        }
        return envoyerCallMeBot(numero, cible, texte);
    }

    private ChannelResult envoyerOpenWaTexte(String numero, String cible, String texte) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chatId", numero + "@c.us");
        body.put("text", texte.length() > 4096 ? texte.substring(0, 4096) : texte);
        return postOpenWa("send-text", body, cible);
    }

    private ChannelResult envoyerOpenWaDocument(String numero, String cible, NotificationAttachment att) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chatId", numero + "@c.us");
        body.put("base64", Base64.getEncoder().encodeToString(att.contenu()));
        body.put("mimetype", (att.mimeType() == null || att.mimeType().isBlank()) ? "application/pdf" : att.mimeType());
        body.put("filename", att.nomFichier());
        body.put("caption", att.nomFichier());
        return postOpenWa("send-document", body, cible);
    }

    private ChannelResult postOpenWa(String route, Map<String, Object> body, String cible) {
        try {
            restClient.post()
                    .uri(openWaUrl + "/api/sessions/{session}/messages/" + route, openWaSession)
                    .header("X-API-Key", openWaApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            log.info("WhatsApp ({}) envoyé via OpenWA à {}", route, PhoneNumberUtils.masquer(cible));
            return ChannelResult.ok("OPENWA", cible);
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            boolean retentable = code >= 500 || code == 429 || code == 408;
            log.warn("OpenWA {} refusé ({}) pour {}", route, code, PhoneNumberUtils.masquer(cible));
            return ChannelResult.echec("OPENWA", cible, "HTTP " + code + " OpenWA (" + route + ")", retentable);
        } catch (RestClientException ex) {
            log.warn("OpenWA injoignable ({}) pour {}", route, PhoneNumberUtils.masquer(cible));
            return ChannelResult.echec("OPENWA", cible, "Passerelle OpenWA injoignable", true);
        }
    }

    private ChannelResult envoyerCallMeBot(String numero, String cible, String texte) {
        try {
            String msg = texte.length() > 1500 ? texte.substring(0, 1500) : texte;
            URI uri = URI.create(API_CALLMEBOT
                    + "?phone=" + enc("+" + numero)
                    + "&apikey=" + enc(callMeBotApiKey)
                    + "&text=" + enc(msg));
            String response = restClient.get().uri(uri).retrieve().body(String.class);
            String lower = response == null ? "" : response.toLowerCase();
            if (lower.contains("error") || lower.contains("invalid")) {
                log.warn("CallMeBot a refusé l'envoi pour {}", PhoneNumberUtils.masquer(numero));
                return ChannelResult.echec("CALLMEBOT", cible, "Rejet CallMeBot", false);
            }
            log.info("WhatsApp envoyé via CallMeBot à {}", PhoneNumberUtils.masquer(numero));
            return ChannelResult.ok("CALLMEBOT", cible);
        } catch (Exception ex) {
            // Ne pas logger l'exception brute si elle contient l'URI avec apikey
            log.warn("CallMeBot injoignable pour {}", PhoneNumberUtils.masquer(numero));
            return ChannelResult.echec("CALLMEBOT", cible, "Service CallMeBot injoignable", true);
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
