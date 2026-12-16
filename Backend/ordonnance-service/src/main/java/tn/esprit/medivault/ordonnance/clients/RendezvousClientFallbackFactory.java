package tn.esprit.medivault.ordonnance.clients;

import feign.FeignException;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.ordonnance.exceptions.RendezVousInvalideException;
import tn.esprit.medivault.ordonnance.exceptions.ServiceIndisponibleException;

/**
 * Repli de l'appel synchrone rendezvous-service (rendez-vous associé à la consultation) :
 *  - 404 : aucun rendez-vous associé à cette consultation -> ordonnance refusée (409), ce n'est pas une panne ;
 *  - rendezvous-service injoignable, disjoncteur ouvert, 5xx -> ServiceIndisponibleException :
 *    l'ordonnance est enregistrée EN_ATTENTE_VERIFICATION (non délivrable tant qu'elle n'est pas vérifiée).
 */
@Component
public class RendezvousClientFallbackFactory implements FallbackFactory<RendezvousClient> {

    @Override
    public RendezvousClient create(Throwable cause) {
        return consultationId -> {
            if (estIntrouvable(cause)) {
                throw new RendezVousInvalideException("Aucun rendez-vous associé à la consultation " + consultationId
                        + " : ordonnance refusée");
            }
            throw new ServiceIndisponibleException("rendezvous-service indisponible : " + cause.getMessage());
        };
    }

    private static boolean estIntrouvable(Throwable cause) {
        for (Throwable t = cause; t != null; t = t.getCause()) {
            if (t instanceof FeignException.NotFound) return true;
        }
        return false;
    }
}
