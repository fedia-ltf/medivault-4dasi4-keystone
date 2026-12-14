package tn.esprit.medivault.soindomicile.notifications;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tn.esprit.medivault.soindomicile.entities.Visite;
import tn.esprit.medivault.soindomicile.pdf.FicheSoin;
import tn.esprit.medivault.soindomicile.pdf.FicheSoinPdf;
import tn.esprit.medivault.soindomicile.services.FicheSoinService;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

/**
 * Prévient l'infirmier sur WhatsApp quand le pharmacien l'affecte à une visite.
 *
 * Trois modes, du plus complet au plus simple :
 *  - OpenWA (clé d'API + session) : le message ET la fiche de soin PDF partent tout seuls ;
 *  - CallMeBot (clé) : le message texte part tout seul (pas de PDF, et seulement vers le numéro lié à la clé) ;
 *  - manuel : un lien wa.me ouvre WhatsApp avec le message déjà écrit (le PDF se télécharge depuis MediVault).
 * Un échec d'envoi est seulement journalisé : il n'annule jamais l'affectation.
 */
@Component
@Slf4j
public class WhatsAppNotifier {

    private static final String API_CALLMEBOT = "https://api.callmebot.com/whatsapp.php";
    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm");

    private final String apiKeyCallMeBot;
    private final OpenWaClient openWa;
    private final FicheSoinService fiches;
    private final RestClient restClient;

    public WhatsAppNotifier(@Value("${medivault.whatsapp.callmebot.apikey:}") String apiKeyCallMeBot,
                            OpenWaClient openWa, FicheSoinService fiches) {
        this.apiKeyCallMeBot = apiKeyCallMeBot == null ? "" : apiKeyCallMeBot.trim();
        this.openWa = openWa;
        this.fiches = fiches;
        SimpleClientHttpRequestFactory delais = new SimpleClientHttpRequestFactory();
        delais.setConnectTimeout(3000);   // l'affectation ne doit pas rester bloquée si le service ne répond pas
        delais.setReadTimeout(8000);
        this.restClient = RestClient.builder().requestFactory(delais).build();
    }

    /** Vrai si un envoi automatique (OpenWA ou CallMeBot) est configuré. */
    public boolean estConfigure() {
        return openWa.estConfigure() || !apiKeyCallMeBot.isEmpty();
    }

    /** Texte envoyé à l'infirmier : patient, soin, adresse, pharmacie. */
    public String message(Visite v) {
        return message(fiches.fiche(v));
    }

    String message(FicheSoin f) {
        StringBuilder m = new StringBuilder()
                .append("*MediVault - Nouveau soin à domicile*\n")
                .append("Bonjour ").append(f.infirmierNom() == null ? "" : f.infirmierNom()).append(",\n")
                .append("Vous êtes affecté(e) au soin suivant (réf. ").append(f.reference()).append(") :\n")
                .append("- Patient : ").append(f.patientNom());
        if (f.patientTelephone() != null) m.append(" (").append(f.patientTelephone()).append(')');
        m.append('\n').append("- Soin : ").append(f.typeSoin());
        if (f.medicament() != null) m.append(" - ").append(f.medicament());
        if (f.dose() != null) m.append(" (").append(f.dose()).append(')');
        m.append('\n');
        if (f.date() != null) m.append("- Date : ").append(f.date().format(FORMAT_DATE)).append('\n');
        m.append("- Adresse : ").append(f.adresse() == null ? "—" : f.adresse()).append('\n');
        if (f.lienCarte() != null) m.append("- Carte : ").append(f.lienCarte()).append('\n');
        if (f.ordonnanceCode() != null) m.append("- Ordonnance : ").append(f.ordonnanceCode()).append('\n');
        m.append("- Pharmacie : ").append(f.pharmacieNom());
        if (f.pharmacieTelephone() != null) m.append(" (").append(f.pharmacieTelephone()).append(')');
        m.append('\n');
        if (f.seuilAlerte() != null) m.append("- Prévenir le médecin si : ").append(FicheSoinPdf.seuils(f.seuilAlerte())).append('\n');
        m.append(openWa.estConfigure() ? "La fiche de soin PDF suit ce message.\n" : "")
                .append("Merci de vous présenter à l'heure.");
        return m.toString();
    }

    /** Lien wa.me qui ouvre WhatsApp vers l'infirmier avec le message déjà écrit. */
    public String lien(Visite v) {
        return "https://wa.me/" + numeroInternational(v.getInfirmierTelephone()) + "?text=" + encoder(message(v)).replace("+", "%20");
    }

    /** Envoi automatique (OpenWA : texte + fiche PDF ; sinon CallMeBot : texte). Renvoie vrai si le message est parti. */
    public boolean envoyer(Visite v) {
        String numero = numeroInternational(v.getInfirmierTelephone());
        if (!estConfigure() || numero.isEmpty()) {
            log.info("WhatsApp : envoi automatique désactivé ou numéro absent, le pharmacien utilisera le lien wa.me (visite {})", v.getId());
            return false;
        }
        FicheSoin fiche = fiches.fiche(v);
        if (openWa.estConfigure()) {
            boolean texte = openWa.envoyerTexte(numero, message(fiche));
            boolean document = false;
            try {
                document = openWa.envoyerDocument(numero, fiches.pdf(fiche), "fiche-soin-" + fiche.reference() + ".pdf",
                        "Fiche de soin " + fiche.reference() + " - " + fiche.patientNom());
            } catch (RuntimeException e) {
                log.warn("Fiche de soin PDF non générée pour la visite {} : {}", v.getId(), e.getMessage());
            }
            log.info("WhatsApp OpenWA pour la visite {} : message {}, fiche PDF {}", v.getId(),
                    texte ? "envoyé" : "refusé", document ? "envoyée" : "non envoyée");
            return texte || document;
        }
        return envoyerParCallMeBot(v, numero, message(fiche));
    }

    private boolean envoyerParCallMeBot(Visite v, String numero, String texte) {
        try {
            URI url = URI.create(API_CALLMEBOT
                    + "?phone=" + encoder("+" + numero)
                    + "&apikey=" + encoder(apiKeyCallMeBot)
                    + "&text=" + encoder(texte));
            String reponse = restClient.get().uri(url).retrieve().body(String.class);
            String bas = reponse == null ? "" : reponse.toLowerCase();
            if (bas.contains("error") || bas.contains("invalid")) {
                log.warn("WhatsApp refusé par CallMeBot pour la visite {} : {}", v.getId(), resume(reponse));
                return false;
            }
            log.info("WhatsApp envoyé à {} (+{}) pour la visite {}", v.getInfirmierNom(), numero, v.getId());
            return true;
        } catch (Exception e) {
            log.warn("Envoi WhatsApp impossible pour la visite {} : {}", v.getId(), e.getMessage());
            return false;
        }
    }

    /** "+216 22 145 870", "0021622145870" ou "22145870" -> "21622145870" (chiffres seulement, avec indicatif). */
    static String numeroInternational(String telephone) {
        if (telephone == null) return "";
        String chiffres = telephone.replaceAll("[^0-9]", "");
        if (chiffres.startsWith("00")) chiffres = chiffres.substring(2);
        if (chiffres.length() == 8) chiffres = "216" + chiffres;    // numéro tunisien saisi sans indicatif
        return chiffres;
    }

    private static String encoder(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** La réponse de CallMeBot est une page HTML : on n'en garde que le texte, en court. */
    private static String resume(String html) {
        String texte = html == null ? "" : html.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
        return texte.length() > 200 ? texte.substring(0, 200) + "…" : texte;
    }
}
