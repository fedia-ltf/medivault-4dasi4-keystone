package tn.esprit.medivault.analyse.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.medivault.analyse.dto.UtilisateurResponse;

/**
 * Appel synchrone (OpenFeign) vers user-service, résolu par Eureka.
 * Avant la saisie d'un résultat : le compte qui saisit est-il bien un LABORANTIN, et est-il actif ?
 * Objectif métier : seul un laboratoire dont le compte est actif peut publier un résultat médical.
 * Si user-service est indisponible, le fallback refuse la saisie (fail-closed, 503).
 */
@FeignClient(name = "user-service", fallbackFactory = UserClientFallbackFactory.class)
public interface UserClient {

    @GetMapping("/api/utilisateurs/{id}")
    UtilisateurResponse trouverUtilisateur(@PathVariable("id") String id);
}
