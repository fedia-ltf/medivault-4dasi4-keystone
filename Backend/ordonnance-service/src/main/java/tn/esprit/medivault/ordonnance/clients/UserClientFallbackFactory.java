package tn.esprit.medivault.ordonnance.clients;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/** user-service absent ou utilisateur introuvable : pas de nom ni d'e-mail (l'ordonnance reste créée). */
@Component
@Slf4j
public class UserClientFallbackFactory implements FallbackFactory<UserClient> {

    @Override
    public UserClient create(Throwable cause) {
        return id -> {
            log.warn("user-service : utilisateur {} non disponible ({})", id, cause.getMessage());
            return null;
        };
    }
}
