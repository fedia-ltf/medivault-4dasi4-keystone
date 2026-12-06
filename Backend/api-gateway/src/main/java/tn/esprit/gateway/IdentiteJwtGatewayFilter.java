package tn.esprit.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Filtre global anti-usurpation d'identité sur l'API Gateway :
 * 1. Supprime systématiquement tout en-tête X-User-Id et X-User-Role envoyé par le client.
 * 2. Reconstruit X-User-Id et X-User-Role exclusivement à partir du jeton JWT Keycloak validé
 *    (rôle depuis realm_access.roles, identifiant interne MediVault via user-service /api/auth/moi).
 */
@Component
public class IdentiteJwtGatewayFilter implements GlobalFilter, Ordered {

    static final String HEADER_USER_ID = "X-User-Id";
    static final String HEADER_USER_ROLE = "X-User-Role";

    private static final Set<String> ROLES = Set.of("PATIENT", "MEDECIN", "PHARMACIEN", "LABORANTIN", "ADMIN");
    private static final long CACHE_TTL_SEC = 300L;
    private static final int CACHE_MAX = 2000;

    private final WebClient webClient;
    private final Map<String, EntreeCache> cacheProfils = new ConcurrentHashMap<>();

    public IdentiteJwtGatewayFilter(WebClient.Builder webClientBuilder) {
        this.webClient = webClientBuilder.build();
    }

    public record ProfilUtilisateur(String id, String role, boolean actif) {
    }

    private record EntreeCache(ProfilUtilisateur profil, Instant expireA) {
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // Ne jamais faire confiance aux en-têtes fournis par le client
        ServerHttpRequest reqSansHeadersClient = exchange.getRequest().mutate()
                .headers(h -> {
                    h.remove(HEADER_USER_ID);
                    h.remove(HEADER_USER_ROLE);
                })
                .build();
        ServerWebExchange echangeNettoye = exchange.mutate().request(reqSansHeadersClient).build();

        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .flatMap(auth -> reconstruireDepuisJwt(echangeNettoye, auth.getToken()))
                .switchIfEmpty(Mono.just(echangeNettoye))
                .flatMap(echange -> {
                    if (echange.getResponse().isCommitted()) {
                        return Mono.empty();
                    }
                    return chain.filter(echange);
                });
    }

    private Mono<ServerWebExchange> reconstruireDepuisJwt(ServerWebExchange exchange, Jwt jwt) {
        String roleJwt = extraireRoleDepuisJwt(jwt);
        String claimId = nonBlank(jwt.getClaimAsString("medivault_user_id"));

        if (claimId != null) {
            return Mono.just(appliquerHeaders(exchange, claimId, roleJwt));
        }

        return resoudreProfil(jwt)
                .flatMap(profil -> {
                    if (!profil.actif()) {
                        exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                        return exchange.getResponse().setComplete().thenReturn(exchange);
                    }
                    String idFinal = nonBlank(profil.id());
                    String roleFinal = roleJwt != null ? roleJwt : nonBlank(profil.role());
                    return Mono.just(appliquerHeaders(exchange, idFinal, roleFinal));
                })
                .switchIfEmpty(Mono.fromSupplier(() -> appliquerHeaders(exchange, null, roleJwt)));
    }

    private ServerWebExchange appliquerHeaders(ServerWebExchange exchange, String userId, String userRole) {
        if (userId == null && userRole == null) {
            return exchange;
        }
        ServerHttpRequest reqMaj = exchange.getRequest().mutate()
                .headers(h -> {
                    h.remove(HEADER_USER_ID);
                    h.remove(HEADER_USER_ROLE);
                    if (userId != null) {
                        h.set(HEADER_USER_ID, userId);
                    }
                    if (userRole != null) {
                        h.set(HEADER_USER_ROLE, userRole);
                    }
                })
                .build();
        return exchange.mutate().request(reqMaj).build();
    }

    private Mono<ProfilUtilisateur> resoudreProfil(Jwt jwt) {
        String cle = cleCache(jwt);
        Instant maintenant = Instant.now();
        EntreeCache enCache = cacheProfils.get(cle);
        if (enCache != null && enCache.expireA().isAfter(maintenant)) {
            return Mono.just(enCache.profil());
        }

        String token = nonBlank(jwt.getTokenValue());
        if (token == null) {
            return Mono.empty();
        }

        return webClient.get()
                .uri("http://USER-SERVICE/api/auth/moi")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .bodyToMono(ProfilUtilisateur.class)
                .timeout(Duration.ofSeconds(2))
                .doOnNext(profil -> {
                    if (profil != null && nonBlank(profil.id()) != null && profil.actif()) {
                        if (cacheProfils.size() >= CACHE_MAX) {
                            cacheProfils.clear();
                        }
                        cacheProfils.put(cle, new EntreeCache(profil, Instant.now().plusSeconds(CACHE_TTL_SEC)));
                    }
                })
                .onErrorResume(ex -> Mono.empty());
    }

    private static String extraireRoleDepuisJwt(Jwt jwt) {
        Object acces = jwt.getClaim("realm_access");
        if (acces instanceof Map<?, ?> map) {
            Object roles = map.get("roles");
            if (roles instanceof Collection<?> liste) {
                for (Object item : liste) {
                    if (item != null) {
                        String candidat = item.toString().trim().toUpperCase();
                        if (ROLES.contains(candidat)) {
                            return candidat;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static String cleCache(Jwt jwt) {
        String sub = nonBlank(jwt.getSubject());
        String email = nonBlank(jwt.getClaimAsString("email"));
        String username = nonBlank(jwt.getClaimAsString("preferred_username"));
        return (sub != null ? sub : "-") + "|" + (email != null ? email : (username != null ? username : "-"));
    }

    private static String nonBlank(String s) {
        return (s != null && !s.isBlank()) ? s.trim() : null;
    }
}
