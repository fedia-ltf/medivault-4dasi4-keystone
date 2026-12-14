package tn.esprit.medivault.dossier.clients;

import feign.FeignException;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.dossier.exceptions.AccesRefuseException;
import tn.esprit.medivault.dossier.exceptions.ServiceIndisponibleException;

/**
 * Réponse de repli de l'appel vers rendezvous-service :
 *  - aucun rendez-vous confirmé (404) : consultation refusée (403), ce n'est pas une panne ;
 *  - rendezvous-service injoignable ou circuit ouvert : refus (503), aucune consultation sans vérification.
 */
@Component
public class RendezvousClientFallbackFactory implements FallbackFactory<RendezvousClient> {

    @Override
    public RendezvousClient create(Throwable cause) {
        return (patientId, professionnelId) -> {
            if (estIntrouvable(cause)) {
                throw new AccesRefuseException("Aucun rendez-vous confirmé entre le patient " + patientId
                        + " et le médecin " + professionnelId + " : consultation refusée");
            }
            throw new ServiceIndisponibleException(
                    "rendezvous-service indisponible : impossible de vérifier le rendez-vous, réessayer plus tard");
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
