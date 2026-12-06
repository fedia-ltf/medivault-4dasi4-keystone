package tn.esprit.medivault.soindomicile.clients;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/** user-service absent ou compte inconnu : la fiche affiche les identifiants à la place des noms. */
@Component
@Slf4j
public class UserClientFallback implements FallbackFactory<UserClient> {

    @Override
    public UserClient create(Throwable cause) {
        return id -> {
            log.warn("user-service indisponible pour {} : {}", id, cause.getMessage());
            return null;
        };
    }
}
