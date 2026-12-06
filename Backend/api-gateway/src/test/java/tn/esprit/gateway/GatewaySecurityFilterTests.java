package tn.esprit.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class GatewaySecurityFilterTests {

    private static Jwt jwtFor(String sub, String email, String role) {
        return Jwt.withTokenValue("tok-" + sub)
                .header("alg", "RS256")
                .subject(sub)
                .claim("email", email)
                .claim("preferred_username", email)
                .claim("realm_access", Map.of("roles", List.of(role)))
                .issuedAt(Instant.now().minusSeconds(30))
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
    }

    @Test
    void devraitSupprimerHeadersClientEtReconstruireIdentiteDepuisJwtEtUserService() {
        ExchangeFunction mockExchange = req -> Mono.just(
                ClientResponse.create(HttpStatus.OK)
                        .header(HttpHeaders.CONTENT_TYPE, "application/json")
                        .body("{\"id\":\"patient-ahmed\",\"role\":\"PATIENT\",\"actif\":true}")
                        .build());

        IdentiteJwtGatewayFilter filtre = new IdentiteJwtGatewayFilter(
                WebClient.builder().exchangeFunction(mockExchange));

        MockServerHttpRequest req = MockServerHttpRequest.get("/api/notifications/destinataire/medecin-karim")
                .header("X-User-Id", "medecin-karim")
                .header("X-User-Role", "ADMIN")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(req);

        AtomicReference<ServerWebExchange> transmis = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            transmis.set(ex);
            return Mono.empty();
        };

        JwtAuthenticationToken auth = new JwtAuthenticationToken(jwtFor("sub-ahmed", "ahmed.benali@medivault.tn", "PATIENT"));

        filtre.filter(exchange, chain)
                .contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(new SecurityContextImpl(auth))))
                .block();

        assertThat(transmis.get()).isNotNull();
        HttpHeaders outHeaders = transmis.get().getRequest().getHeaders();
        assertThat(outHeaders.getFirst("X-User-Id")).isEqualTo("patient-ahmed");
        assertThat(outHeaders.getFirst("X-User-Role")).isEqualTo("PATIENT");
    }

    @Test
    void devraitSupprimerHeadersFalsifiesMemeSansProfilUserService() {
        ExchangeFunction failingUserService = req -> Mono.error(new RuntimeException("user-service indisponible"));
        IdentiteJwtGatewayFilter filtre = new IdentiteJwtGatewayFilter(
                WebClient.builder().exchangeFunction(failingUserService));

        MockServerHttpRequest req = MockServerHttpRequest.get("/api/notifications/moi")
                .header("X-User-Id", "admin")
                .header("X-User-Role", "ADMIN")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(req);

        AtomicReference<ServerWebExchange> transmis = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            transmis.set(ex);
            return Mono.empty();
        };

        JwtAuthenticationToken auth = new JwtAuthenticationToken(jwtFor("sub-karim", "karim.trabelsi@medivault.tn", "MEDECIN"));

        filtre.filter(exchange, chain)
                .contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(new SecurityContextImpl(auth))))
                .block();

        assertThat(transmis.get()).isNotNull();
        HttpHeaders outHeaders = transmis.get().getRequest().getHeaders();
        assertThat(outHeaders.getFirst("X-User-Id")).isNull();
        assertThat(outHeaders.getFirst("X-User-Role")).isEqualTo("MEDECIN");
    }

    @Test
    void devraitSupprimerHeadersClientSurRequeteNonAuthentifiee() {
        IdentiteJwtGatewayFilter filtre = new IdentiteJwtGatewayFilter(WebClient.builder());

        MockServerHttpRequest req = MockServerHttpRequest.get("/api/auth/login")
                .header("X-User-Id", "admin")
                .header("X-User-Role", "ADMIN")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(req);

        AtomicReference<ServerWebExchange> transmis = new AtomicReference<>();
        GatewayFilterChain chain = ex -> {
            transmis.set(ex);
            return Mono.empty();
        };

        filtre.filter(exchange, chain).block();

        assertThat(transmis.get()).isNotNull();
        assertThat(transmis.get().getRequest().getHeaders().getFirst("X-User-Id")).isNull();
        assertThat(transmis.get().getRequest().getHeaders().getFirst("X-User-Role")).isNull();
    }
}
