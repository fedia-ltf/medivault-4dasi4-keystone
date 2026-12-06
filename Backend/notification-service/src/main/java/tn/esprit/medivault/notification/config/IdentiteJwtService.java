package tn.esprit.medivault.notification.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Résolution sécurisée de l'identité MediVault :
 * - En mode sécurisé (medivault.security.enabled=true) : les en-têtes X-User-Id / X-User-Role fournis par
 *   les requêtes HTTP ne sont JAMAIS utilisés comme source de confiance ; l'identité et le rôle proviennent
 *   exclusivement du JWT Keycloak validé et de la correspondance vérifiée auprès de user-service (/api/auth/moi).
 * - Si l'identité ne peut pas être résolue ou si le compte est désactivé, l'accès est systématiquement refusé.
 */
@Service
@Slf4j
public class IdentiteJwtService {

    private static final long CACHE_TTL_SECOND = 300L;
    private static final int CACHE_MAX_ENTRIES = 2000;

    private final UserClient userClient;
    private final boolean securityEnabled;
    private final Map<String, EntreeCache> cacheIdentites = new ConcurrentHashMap<>();

    public IdentiteJwtService(
            UserClient userClient,
            @Value("${medivault.security.enabled:false}") boolean securityEnabled) {
        this.userClient = userClient;
        this.securityEnabled = securityEnabled;
    }

    public record IdentiteResolue(String userId, boolean estAdmin) {
    }

    private record EntreeCache(UtilisateurSummaryResponse profil, Instant expireA) {
    }

    public IdentiteResolue resoudre(Authentication authentication, String headerUserId, String headerUserRole) {
        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)
                && authentication.getPrincipal() instanceof Jwt jwt) {
            return resoudreDepuisJwt(jwt, authentication);
        }

        if (securityEnabled) {
            throw new AccessDeniedException("Authentification JWT requise pour accéder aux notifications.");
        }

        // Mode local/test uniquement (medivault.security.enabled=false) : impose tout de même une identité non vide
        String userId = nonBlank(headerUserId);
        if (userId == null) {
            throw new AccessDeniedException("Identité utilisateur introuvable.");
        }
        boolean estAdmin = "ADMIN".equalsIgnoreCase(nonBlank(headerUserRole));
        return new IdentiteResolue(userId, estAdmin);
    }

    private IdentiteResolue resoudreDepuisJwt(Jwt jwt, Authentication authentication) {
        boolean estAdmin = hasAuthorityAdmin(authentication);

        // 1. Claim explicite éventuel (tests unitaires / jeton enrichi)
        String claimId = nonBlank(jwt.getClaimAsString("medivault_user_id"));
        if (claimId != null) {
            return new IdentiteResolue(claimId, estAdmin);
        }

        // 2. Correspondance vérifiée auprès de user-service (/api/auth/moi) avec le jeton Keycloak validé
        UtilisateurSummaryResponse profil = resoudreProfilViaUserService(jwt);
        if (profil != null) {
            if (!profil.actif()) {
                throw new AccessDeniedException("Compte MediVault désactivé.");
            }
            String id = nonBlank(profil.id());
            if (id != null) {
                return new IdentiteResolue(id, estAdmin);
            }
        }

        log.warn("Refus d'accès : impossible de résoudre l'identifiant MediVault pour le sujet JWT {}", jwt.getSubject());
        throw new AccessDeniedException("Identité MediVault introuvable ou non résolue pour ce jeton JWT.");
    }

    private UtilisateurSummaryResponse resoudreProfilViaUserService(Jwt jwt) {
        String cleCache = construireCleCache(jwt);
        Instant maintenant = Instant.now();
        EntreeCache enCache = cacheIdentites.get(cleCache);
        if (enCache != null && enCache.expireA().isAfter(maintenant)) {
            return enCache.profil();
        }

        String tokenValue = nonBlank(jwt.getTokenValue());
        if (tokenValue == null) {
            return null;
        }

        UtilisateurSummaryResponse profil = userClient.trouverMonProfil("Bearer " + tokenValue);
        if (profil != null && nonBlank(profil.id()) != null && profil.actif()) {
            if (cacheIdentites.size() >= CACHE_MAX_ENTRIES) {
                cacheIdentites.clear();
            }
            cacheIdentites.put(cleCache, new EntreeCache(profil, maintenant.plusSeconds(CACHE_TTL_SECOND)));
        }
        return profil;
    }

    private static String construireCleCache(Jwt jwt) {
        String sub = nonBlank(jwt.getSubject());
        String email = nonBlank(jwt.getClaimAsString("email"));
        String username = nonBlank(jwt.getClaimAsString("preferred_username"));
        return (sub != null ? sub : "-") + "|" + (email != null ? email : (username != null ? username : "-"));
    }

    private static boolean hasAuthorityAdmin(Authentication authentication) {
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if ("ROLE_ADMIN".equalsIgnoreCase(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private static String nonBlank(String value) {
        return (value != null && !value.isBlank()) ? value.trim() : null;
    }
}
