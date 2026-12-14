package tn.esprit.medivault.ordonnance.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.medivault.ordonnance.dto.UtilisateurDTO;

/** Communication synchrone vers user-service : e-mail et nom du patient, nom du médecin (PDF de l'ordonnance). */
@FeignClient(name = "user-service", fallbackFactory = UserClientFallbackFactory.class)
public interface UserClient {

    @GetMapping("/api/utilisateurs/{id}")
    UtilisateurDTO trouver(@PathVariable("id") String id);
}
