package tn.esprit.medivault.medicament.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keycloak dans medicament-service : le jeton JWT est vérifié ici aussi, pas seulement dans la Gateway.
 *
 * - medivault.security.enabled=true (Docker) : toute requête doit porter un jeton Keycloak valide
 *   (signature vérifiée avec les clés publiques du realm medivault), sinon 401. Les rôles sont lus
 *   dans le jeton (realm_access.roles) : c'est le jeton qui fait foi, plus seulement l'en-tête de la Gateway.
 * - medivault.security.enabled=false (défaut, tests, lancement local sans Keycloak) : pas de contrôle du jeton.
 *
 * Exception : POST /api/ventes sans jeton reste accepté, car soin-domicile-service déclare la vente
 * d'une injection par Feign, d'un service à l'autre (sans jeton). Avec un jeton, il est vérifié.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    static final Set<String> ROLES = Set.of("PATIENT", "MEDECIN", "PHARMACIEN", "LABORANTIN", "ADMIN");

    @Bean
    @ConditionalOnProperty(name = "medivault.security.enabled", havingValue = "true")
    public SecurityFilterChain filtreKeycloak(HttpSecurity http, ObjectMapper json) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h.frameOptions(f -> f.sameOrigin()))          // console H2 (cadres)
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/v3/api-docs/**",
                                "/swagger-ui/**", "/swagger-ui.html", "/h2-console/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/ventes").permitAll()   // appel interne Feign (voir plus haut)
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.jwtAuthenticationConverter(rolesDuJeton()))
                        .authenticationEntryPoint((req, res, e) -> ecrire(res, json, HttpStatus.UNAUTHORIZED,
                                "Non authentifié", "Jeton Keycloak absent, expiré ou invalide : connectez-vous.")))
                .exceptionHandling(e -> e.accessDeniedHandler((req, res, ex) -> ecrire(res, json, HttpStatus.FORBIDDEN,
                        "Accès refusé", "Votre rôle ne permet pas cette action.")));
        return http.build();
    }

    @Bean
    @ConditionalOnProperty(name = "medivault.security.enabled", havingValue = "false", matchIfMissing = true)
    public SecurityFilterChain filtreOuvert(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .headers(h -> h.frameOptions(f -> f.sameOrigin()))
                .authorizeHttpRequests(a -> a.anyRequest().permitAll());
        return http.build();
    }

    /** Clés publiques du realm : seules les signatures de Keycloak sont acceptées */
    @Bean
    @ConditionalOnProperty(name = "medivault.security.enabled", havingValue = "true")
    public JwtDecoder jwtDecoder(@Value("${medivault.security.jwk-set-uri:http://localhost:8180/realms/medivault/protocol/openid-connect/certs}") String jwkSetUri) {
        return NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
    }

    /** realm_access.roles du jeton -> ROLE_ADMIN, ROLE_PHARMACIEN… */
    public static JwtAuthenticationConverter rolesDuJeton() {
        JwtAuthenticationConverter convertisseur = new JwtAuthenticationConverter();
        convertisseur.setJwtGrantedAuthoritiesConverter(jwt -> {
            Map<String, Object> acces = jwt.getClaim("realm_access");
            Object roles = acces == null ? null : acces.get("roles");
            if (!(roles instanceof Collection<?> liste)) {
                return List.<GrantedAuthority>of();
            }
            return liste.stream().map(Object::toString).filter(ROLES::contains)
                    .<GrantedAuthority>map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
        });
        return convertisseur;
    }

    private static void ecrire(HttpServletResponse res, ObjectMapper json, HttpStatus statut, String titre, String detail) throws IOException {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(statut, detail);
        probleme.setTitle(titre);
        res.setStatus(statut.value());
        res.setContentType("application/problem+json");
        res.setCharacterEncoding("UTF-8");
        json.writeValue(res.getWriter(), probleme);
    }
}
