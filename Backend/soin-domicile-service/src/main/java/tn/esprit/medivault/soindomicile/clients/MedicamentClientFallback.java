package tn.esprit.medivault.soindomicile.clients;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.medivault.soindomicile.exceptions.RegleMetierException;

/**
 * Repli de l'appel synchrone medicament-service (POST /api/ventes) :
 *  - 4xx : medicament-service a répondu mais REFUSE la vente (pas de quota, quota épuisé, pharmacie suspendue,
 *          ordonnance sans ce médicament...) -> 409 avec SA raison, pour que le pharmacien sache quoi corriger ;
 *  - panne, délai dépassé, disjoncteur ouvert, 5xx -> 503 « indisponible ».
 */
@Component
public class MedicamentClientFallback implements FallbackFactory<MedicamentClient> {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public MedicamentClient create(Throwable cause) {
        return vente -> {
            if (cause instanceof FeignException fe && fe.status() >= 400 && fe.status() < 500) {
                throw new RegleMetierException("Vente du médicament sensible refusée : " + raison(fe));   // 409
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "medicament-service indisponible : acceptation refusée");                         // 503
        };
    }

    /** Le « detail » du ProblemDetail renvoyé par medicament-service (ex. « Aucun quota n'est attribué... »). */
    static String raison(FeignException fe) {
        try {
            JsonNode corps = JSON.readTree(fe.contentUTF8());
            if (corps != null && corps.hasNonNull("detail")) return corps.get("detail").asText();
            if (corps != null && corps.hasNonNull("title")) return corps.get("title").asText();
        } catch (Exception ignoree) {
            // corps absent ou non JSON
        }
        return "erreur " + fe.status();
    }
}
