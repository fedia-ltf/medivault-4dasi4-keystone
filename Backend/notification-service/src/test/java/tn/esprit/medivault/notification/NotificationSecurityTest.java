package tn.esprit.medivault.notification;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.CreerNotificationCommand;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;
import tn.esprit.medivault.notification.repository.EvenementConsommeRepository;
import tn.esprit.medivault.notification.repository.LivraisonNotificationRepository;
import tn.esprit.medivault.notification.repository.NotificationRepository;
import tn.esprit.medivault.notification.repository.PreferenceNotificationRepository;
import tn.esprit.medivault.notification.service.INotificationService;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "medivault.security.enabled=true",
        "medivault.security.jwk-set-uri=http://localhost:8180/realms/medivault/protocol/openid-connect/certs"
})
@AutoConfigureMockMvc
class NotificationSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private INotificationService notificationService;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private LivraisonNotificationRepository livraisonRepository;

    @Autowired
    private PreferenceNotificationRepository preferenceRepository;

    @Autowired
    private EvenementConsommeRepository evenementConsommeRepository;

    @MockitoBean
    private JwtDecoder jwtDecoder;
    @MockitoBean
    private RabbitTemplate rabbitTemplate;
    @MockitoBean
    private UserClient userClient;

    private static Jwt buildJwt(String tokenValue, String sub, String email, String role) {
        return Jwt.withTokenValue(tokenValue)
                .header("alg", "RS256")
                .subject(sub)
                .claim("email", email)
                .claim("preferred_username", email)
                .claim("realm_access", Map.of("roles", List.of(role)))
                .issuedAt(Instant.now().minusSeconds(60))
                .expiresAt(Instant.now().plusSeconds(600))
                .build();
    }

    @BeforeEach
    void setup() {
        livraisonRepository.deleteAll();
        preferenceRepository.deleteAll();
        notificationRepository.deleteAll();
        evenementConsommeRepository.deleteAll();

        notificationService.creerEtDiffuser(new CreerNotificationCommand(
                "patient-ahmed", "PATIENT", CategorieNotification.RENDEZVOUS,
                "RendezVousConfirme", "rendezvous-service", "RDV confirmé patient",
                "Confirmation de RDV patient", PrioriteNotification.NORMALE,
                "RENDEZVOUS", "1", "evt-sec-1", "SEC-KEY-1", false));

        notificationService.creerEtDiffuser(new CreerNotificationCommand(
                "medecin-karim", "MEDECIN", CategorieNotification.RENDEZVOUS,
                "RendezVousConfirme", "rendezvous-service", "RDV confirmé médecin",
                "Confirmation de RDV médecin", PrioriteNotification.NORMALE,
                "RENDEZVOUS", "1", "evt-sec-2", "SEC-KEY-2", false));

        when(jwtDecoder.decode("jwt-patient")).thenReturn(
                buildJwt("jwt-patient", "sub-ahmed", "ahmed.benali@medivault.tn", "PATIENT"));
        when(jwtDecoder.decode("jwt-medecin")).thenReturn(
                buildJwt("jwt-medecin", "sub-karim", "karim.trabelsi@medivault.tn", "MEDECIN"));
        when(jwtDecoder.decode("jwt-admin")).thenReturn(
                buildJwt("jwt-admin", "sub-admin", "admin@medivault.tn", "ADMIN"));
        when(jwtDecoder.decode("jwt-inconnu")).thenReturn(
                buildJwt("jwt-inconnu", "sub-inconnu", "inconnu@medivault.tn", "PATIENT"));
        when(jwtDecoder.decode("jwt-inactif")).thenReturn(
                buildJwt("jwt-inactif", "sub-inactif", "inactif@medivault.tn", "PATIENT"));
        when(jwtDecoder.decode("jwt-invalide")).thenThrow(
                new JwtValidationException("Jeton expiré", List.of(new OAuth2Error("invalid_token"))));

        when(userClient.trouverMonProfil("Bearer jwt-patient")).thenReturn(
                new UtilisateurSummaryResponse("patient-ahmed", "Ben Ali", "Ahmed", "ahmed.benali@medivault.tn", "PATIENT", true));
        when(userClient.trouverMonProfil("Bearer jwt-medecin")).thenReturn(
                new UtilisateurSummaryResponse("medecin-karim", "Trabelsi", "Karim", "karim.trabelsi@medivault.tn", "MEDECIN", true));
        when(userClient.trouverMonProfil("Bearer jwt-admin")).thenReturn(
                new UtilisateurSummaryResponse("admin", "Admin", "MediVault", "admin@medivault.tn", "ADMIN", true));
        when(userClient.trouverMonProfil("Bearer jwt-inconnu")).thenReturn(null);
        when(userClient.trouverMonProfil("Bearer jwt-inactif")).thenReturn(
                new UtilisateurSummaryResponse("patient-inactif", "Test", "Inactif", "inactif@medivault.tn", "PATIENT", false));
    }

    @Test
    void requeteSansJetonOuJetonInvalideEstRefuseeEn401() throws Exception {
        mockMvc.perform(get("/api/notifications/moi"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Non authentifié"));

        mockMvc.perform(get("/api/notifications/moi")
                        .header("Authorization", "Bearer jwt-invalide"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/notifications/stream/patient-ahmed")
                        .param("access_token", "jwt-invalide")
                        .accept(MediaType.TEXT_EVENT_STREAM_VALUE))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void patientAvecSonPropreJwtAccedeASesNotificationsEtJamaisAuxAutresNiHeadersFalsifies() throws Exception {
        // JWT réel sans claim medivault_user_id, résolu via /api/auth/moi
        mockMvc.perform(get("/api/notifications/destinataire/patient-ahmed")
                        .header("Authorization", "Bearer jwt-patient"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].destinataireId", is("patient-ahmed")));

        // Même si le client falsifie X-User-Id et X-User-Role, /moi reste strictement limité au propriétaire réel du JWT
        mockMvc.perform(get("/api/notifications/moi")
                        .header("Authorization", "Bearer jwt-patient")
                        .header("X-User-Id", "medecin-karim")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].destinataireId", is("patient-ahmed")));

        // PATIENT avec X-User-Id=medecin-karim falsifié tentant de lire les notifications du médecin -> 403
        mockMvc.perform(get("/api/notifications/destinataire/medecin-karim")
                        .header("Authorization", "Bearer jwt-patient")
                        .header("X-User-Id", "medecin-karim")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isForbidden());

        // PATIENT avec X-User-Role=ADMIN falsifié sur la supervision globale -> 403
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer jwt-patient")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Accès refusé"));
    }

    @Test
    void securisationFluxSseContreUsurpationEtIdentiteNonResolue() throws Exception {
        // PATIENT authentifié -> son propre SSE via ?access_token= autorisé (200)
        mockMvc.perform(get("/api/notifications/stream/patient-ahmed")
                        .param("access_token", "jwt-patient")
                        .accept(MediaType.TEXT_EVENT_STREAM_VALUE))
                .andExpect(status().isOk());

        // PATIENT essayant le SSE d'un MEDECIN (sans header X-User-Id ou avec header falsifié) -> 403
        mockMvc.perform(get("/api/notifications/stream/medecin-karim")
                        .param("access_token", "jwt-patient")
                        .accept(MediaType.TEXT_EVENT_STREAM_VALUE))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/notifications/stream/medecin-karim")
                        .header("Authorization", "Bearer jwt-patient")
                        .header("X-User-Id", "medecin-karim")
                        .header("X-User-Role", "ADMIN")
                        .accept(MediaType.TEXT_EVENT_STREAM_VALUE))
                .andExpect(status().isForbidden());

        // MEDECIN tentant d'usurper ADMIN sur /api/notifications -> 403
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer jwt-medecin")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isForbidden());

        // SSE avec JWT dont l'identité MediVault ne peut pas être résolue ou compte désactivé -> 403
        mockMvc.perform(get("/api/notifications/stream/patient-ahmed")
                        .param("access_token", "jwt-inconnu")
                        .header("X-User-Id", "patient-ahmed")
                        .accept(MediaType.TEXT_EVENT_STREAM_VALUE))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/notifications/stream/patient-inactif")
                        .param("access_token", "jwt-inactif")
                        .accept(MediaType.TEXT_EVENT_STREAM_VALUE))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminAvecSonPropreJwtAccedeASupervisionGlobale() throws Exception {
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer jwt-admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }
}
