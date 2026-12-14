package tn.esprit.medivault.dossier.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.medivault.dossier.dto.UtilisateurResponse;

/**
 * Appel synchrone (OpenFeign) vers user-service, résolu par Eureka.
 * Contrat : « dossier -> user : le professionnel existe et est actif ? ».
 * Avant d'ajouter, modifier ou supprimer une consultation, dossier-service vérifie que le medecinId
 * est un compte MEDECIN actif. Si user-service est indisponible, le fallback refuse (fail-closed, 503).
 */
@FeignClient(name = "user-service", fallbackFactory = UserClientFallbackFactory.class)
public interface UserClient {

    @GetMapping("/api/utilisateurs/{id}")
    UtilisateurResponse trouverUtilisateur(@PathVariable("id") String id);
}
