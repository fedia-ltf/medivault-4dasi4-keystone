package tn.esprit.medivault.medicament.config;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Le rôle de la personne qui appelle.
 * Jeton Keycloak vérifié (sécurité active) : le rôle vient du jeton, il ne peut pas être falsifié.
 * Sinon : l'en-tête X-User-Role posé par la Gateway (null pour un appel interne d'un autre microservice).
 */
public final class Identite {

    private Identite() {
    }

    public static String role(String enTeteRole) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jeton) {
            return jeton.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                    .filter(a -> a.startsWith("ROLE_")).map(a -> a.substring(5))
                    .filter(SecurityConfig.ROLES::contains)
                    .min((a, b) -> "ADMIN".equals(a) ? -1 : "ADMIN".equals(b) ? 1 : a.compareTo(b))
                    .orElse("AUCUN");
        }
        return enTeteRole;
    }
}
