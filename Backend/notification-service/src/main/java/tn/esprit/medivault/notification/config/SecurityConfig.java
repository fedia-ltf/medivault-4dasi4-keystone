package tn.esprit.medivault.notification.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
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
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sécurité de notification-service alignée sur user-service :
 * - medivault.security.enabled=false (défaut local/tests) : endpoints ouverts (contrôle par X-User-Id / X-User-Role conservé dans le contrôleur)
 * - medivault.security.enabled=true (profil keycloak) : JWT Keycloak obligatoire, rôles lus depuis realm_access.roles.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Set<String> ROLES = Set.of("PATIENT", "MEDECIN", "PHARMACIEN", "LABORANTIN", "ADMIN");

    @Bean
    @ConditionalOnProperty(name = "medivault.security.enabled", havingValue = "true")
    public SecurityFilterChain filtreSecurise(HttpSecurity http, ObjectMapper objectMapper) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/notifications").hasRole("ADMIN")
                        .requestMatchers("/api/notifications/**").authenticated()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o
                        .bearerTokenResolver(sseCompatibleBearerTokenResolver())
                        .jwt(j -> j.jwtAuthenticationConverter(convertisseurDeRoles()))
                        .authenticationEntryPoint((req, res, e) -> ecrire(res, objectMapper, HttpStatus.UNAUTHORIZED,
                                "Non authentifié", "Connectez-vous pour accéder à vos notifications.")))
                .exceptionHandling(e -> e.accessDeniedHandler((req, res, ex) -> ecrire(res, objectMapper, HttpStatus.FORBIDDEN,
                        "Accès refusé", "Votre rôle ou identité ne permet pas d'accéder à cette ressource.")));
        return http.build();
    }

    @Bean
    @ConditionalOnProperty(name = "medivault.security.enabled", havingValue = "false", matchIfMissing = true)
    public SecurityFilterChain filtreOuvert(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable).authorizeHttpRequests(a -> a.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    @ConditionalOnProperty(name = "medivault.security.enabled", havingValue = "true")
    public JwtDecoder jwtDecoder(@Value("${medivault.security.jwk-set-uri}") String jwkSetUri) {
        return NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
    }

    /**
     * Permet à EventSource (SSE) de transmettre le jeton via ?access_token=... si l'en-tête Authorization est absent.
     */
    private BearerTokenResolver sseCompatibleBearerTokenResolver() {
        DefaultBearerTokenResolver defaultResolver = new DefaultBearerTokenResolver();
        return (HttpServletRequest request) -> {
            String headerToken = defaultResolver.resolve(request);
            if (headerToken != null && !headerToken.isBlank()) {
                return headerToken;
            }
            String uri = request.getRequestURI();
            if (uri != null && uri.startsWith("/api/notifications/stream/")) {
                String paramToken = request.getParameter("access_token");
                return (paramToken != null && !paramToken.isBlank()) ? paramToken : null;
            }
            return null;
        };
    }

    private JwtAuthenticationConverter convertisseurDeRoles() {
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

    private static void ecrire(HttpServletResponse res, ObjectMapper mapper, HttpStatus statut, String titre, String detail) throws IOException {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(statut, detail);
        probleme.setTitle(titre);
        res.setStatus(statut.value());
        res.setContentType("application/problem+json");
        res.setCharacterEncoding("UTF-8");
        mapper.writeValue(res.getWriter(), probleme);
    }
}
