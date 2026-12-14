package tn.esprit.medivault.notification.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;

@Component
@Slf4j
public class UserClientFallback implements UserClient {

    @Override
    public UtilisateurSummaryResponse trouverParId(String id) {
        log.debug("user-service indisponible ou utilisateur {} non résolu par fallback, envoi in-app maintenu.", id);
        return null;
    }

    @Override
    public UtilisateurSummaryResponse trouverMonProfil(String authorization) {
        log.warn("user-service indisponible lors de la résolution du profil JWT (/api/auth/moi).");
        return null;
    }
}
