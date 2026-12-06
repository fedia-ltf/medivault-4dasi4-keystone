package tn.esprit.medivault.notification.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;

@FeignClient(name = "user-service", fallback = UserClientFallback.class)
public interface UserClient {

    @GetMapping("/api/utilisateurs/{id}")
    UtilisateurSummaryResponse trouverParId(@PathVariable("id") String id);

    @GetMapping("/api/auth/moi")
    UtilisateurSummaryResponse trouverMonProfil(@RequestHeader("Authorization") String authorization);
}
