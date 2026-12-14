package tn.esprit.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "eureka.client.register-with-eureka=false",
        "eureka.client.fetch-registry=false"
})
class GatewayNotificationRouteTests {

    @Autowired
    private RouteLocator routeLocator;

    @Autowired
    private Environment environment;

    @Autowired
    private ApplicationContext applicationContext;

    @MockitoBean
    private ReactiveJwtDecoder jwtDecoder;

    @Test
    void devraitExposerRouteNotificationEtConserverRoutesExistantes() {
        List<Route> routes = routeLocator.getRoutes().collectList().block();
        assertThat(routes).isNotNull();

        Map<String, String> urisParId = routes.stream()
                .collect(java.util.stream.Collectors.toMap(Route::getId, r -> r.getUri().toString(), (a, b) -> a));

        assertThat(urisParId).containsEntry("medicament", "lb://MEDICAMENT-SERVICE");
        assertThat(urisParId).containsEntry("user", "lb://USER-SERVICE");
        assertThat(urisParId).containsEntry("ordonnance", "lb://ORDONNANCE-SERVICE");
        assertThat(urisParId).containsEntry("dossier", "lb://DOSSIER-SERVICE");
        assertThat(urisParId).containsEntry("soin-domicile", "lb://SOIN-DOMICILE-SERVICE");
        assertThat(urisParId).containsEntry("analyse", "lb://ANALYSE-SERVICE");
        assertThat(urisParId).containsEntry("rendezvous", "lb://RENDEZVOUS-SERVICE");
        assertThat(urisParId).containsEntry("notification", "lb://NOTIFICATION-SERVICE");

        assertThat(urisParId).containsEntry("docs-notification", "lb://NOTIFICATION-SERVICE");
        assertThat(urisParId).containsEntry("docs-rendezvous", "lb://RENDEZVOUS-SERVICE");

        assertThat(environment.getProperty("springdoc.swagger-ui.urls[7].name")).isEqualTo("notification-service");
        assertThat(environment.getProperty("springdoc.swagger-ui.urls[7].url")).isEqualTo("/docs/notification");
        assertThat(environment.getProperty("spring.cloud.gateway.server.webflux.routes[7].predicates[0]"))
                .isEqualTo("Path=/api/notifications/**");
    }

    @Test
    void devraitExigerJwtPourApiNotificationsEtAutoriserSwaggerDocs() {
        WebTestClient client = WebTestClient.bindToApplicationContext(applicationContext)
                .configureClient()
                .build();

        client.get().uri("/api/notifications/moi")
                .exchange()
                .expectStatus().isUnauthorized();

        // /docs/notification est public (permitAll via /docs/**) : si la sécurité passait, il ne doit pas renvoyer 401/403
        client.get().uri("/docs/notification")
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotIn(401, 403));

        // SSE ?access_token=... sur /api/notifications/stream/** doit invoquer jwtDecoder
        Jwt jwt = Jwt.withTokenValue("sse-token-demo")
                .header("alg", "none")
                .subject("patient-ahmed")
                .claim("realm_access", Map.of("roles", List.of("PATIENT")))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        when(jwtDecoder.decode("sse-token-demo")).thenReturn(Mono.just(jwt));

        client.get().uri("/api/notifications/stream/patient-ahmed?access_token=sse-token-demo")
                .header(HttpHeaders.ACCEPT, "text/event-stream")
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotIn(401, 403));

        verify(jwtDecoder).decode("sse-token-demo");
    }
}
