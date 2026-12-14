package tn.esprit.medivault.analyse.client;

import feign.FeignException;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.medivault.analyse.exception.AccesRefuseException;

/**
 * Réponse de repli de l'appel vers user-service :
 *  - compte introuvable (404 de user-service) : saisie refusée (403), ce n'est pas une panne ;
 *  - user-service injoignable ou circuit ouvert : saisie refusée (503), aucun résultat sans vérification.
 */
@Component
public class UserClientFallbackFactory implements FallbackFactory<UserClient> {

    @Override
    public UserClient create(Throwable cause) {
        return id -> {
            if (estIntrouvable(cause)) {
                throw new AccesRefuseException("Le compte " + id + " n'existe pas dans user-service :"
                        + " saisie du résultat refusée");
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "user-service indisponible : saisie du résultat refusée, réessayer plus tard");
        };
    }

    private static boolean estIntrouvable(Throwable cause) {
        for (Throwable t = cause; t != null; t = t.getCause()) {
            if (t instanceof FeignException.NotFound) {
                return true;
            }
        }
        return false;
    }
}
