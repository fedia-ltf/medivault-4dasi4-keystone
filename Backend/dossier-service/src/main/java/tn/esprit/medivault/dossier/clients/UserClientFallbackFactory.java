package tn.esprit.medivault.dossier.clients;

import feign.FeignException;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.dossier.exceptions.AccesRefuseException;
import tn.esprit.medivault.dossier.exceptions.ServiceIndisponibleException;

/**
 * Réponse de repli de l'appel vers user-service :
 *  - compte introuvable (404 de user-service) : accès refusé (403), ce n'est pas une panne ;
 *  - user-service injoignable ou circuit ouvert : accès refusé (503), aucune écriture sans vérification.
 */
@Component
public class UserClientFallbackFactory implements FallbackFactory<UserClient> {

    @Override
    public UserClient create(Throwable cause) {
        return id -> {
            if (estIntrouvable(cause)) {
                throw new AccesRefuseException("Le compte " + id + " n'existe pas dans user-service :"
                        + " opération sur la consultation refusée");
            }
            throw new ServiceIndisponibleException(
                    "user-service indisponible : impossible de vérifier le médecin, réessayer plus tard");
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
