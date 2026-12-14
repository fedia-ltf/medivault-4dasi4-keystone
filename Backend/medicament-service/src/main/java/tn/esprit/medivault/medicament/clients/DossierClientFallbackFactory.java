package tn.esprit.medivault.medicament.clients;

import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.medicament.dto.ExterneDtos;

import java.util.List;

// PLAN B de l'appel vers dossier-service : pas de dossier (404) ou service en panne = aucune allergie connue.
// La vente continue avec les autres contrôles (ordonnance, quota) ; la panne est écrite dans les logs.
@Component
@Slf4j
public class DossierClientFallbackFactory implements FallbackFactory<DossierClient> {

    @Override
    public DossierClient create(Throwable cause) {
        return patientId -> {
            if (!(cause instanceof FeignException.NotFound)) {
                log.warn("dossier-service indisponible, allergies non vérifiées pour {} ({})", patientId, cause.toString());
            }
            return new ExterneDtos.Allergies(patientId, List.of());
        };
    }
}
