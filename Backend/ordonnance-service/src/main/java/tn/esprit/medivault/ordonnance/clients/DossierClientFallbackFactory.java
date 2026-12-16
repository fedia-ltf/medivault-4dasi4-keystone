package tn.esprit.medivault.ordonnance.clients;

import feign.FeignException;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.ordonnance.dto.AllergieResponseDTO;
import tn.esprit.medivault.ordonnance.exceptions.ServiceIndisponibleException;

import java.util.List;

/**
 * Repli de l'appel synchrone dossier-service (allergies du patient) :
 *  - 404 « aucun dossier » : le patient n'a pas encore de dossier, donc aucune allergie connue -> liste vide
 *    (ce n'est PAS une panne : l'ordonnance peut être validée) ;
 *  - dossier-service injoignable, trop lent, disjoncteur ouvert, 5xx -> ServiceIndisponibleException :
 *    l'ordonnance est enregistrée EN_ATTENTE_VERIFICATION (on ne valide pas sans contrôle des allergies).
 */
@Component
public class DossierClientFallbackFactory implements FallbackFactory<DossierClient> {

    @Override
    public DossierClient create(Throwable cause) {
        return patientId -> {
            if (estIntrouvable(cause)) {
                return new AllergieResponseDTO(patientId, List.of());
            }
            throw new ServiceIndisponibleException("dossier-service indisponible : " + cause.getMessage());
        };
    }

    private static boolean estIntrouvable(Throwable cause) {
        for (Throwable t = cause; t != null; t = t.getCause()) {
            if (t instanceof FeignException.NotFound) return true;
        }
        return false;
    }
}
