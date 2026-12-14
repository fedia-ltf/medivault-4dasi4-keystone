package tn.esprit.medivault.soindomicile.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.medivault.soindomicile.dto.UtilisateurDTO;

/** Noms, téléphones et adresses du patient, de la pharmacie et du médecin (fiche de soin, message WhatsApp). */
@FeignClient(name = "user-service", fallbackFactory = UserClientFallback.class)
public interface UserClient {

    @GetMapping("/api/utilisateurs/{id}")
    UtilisateurDTO trouver(@PathVariable("id") String id);
}
