package tn.esprit.medivault.notification;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.CreerNotificationCommand;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;
import tn.esprit.medivault.notification.repository.EvenementConsommeRepository;
import tn.esprit.medivault.notification.repository.LivraisonNotificationRepository;
import tn.esprit.medivault.notification.repository.NotificationRepository;
import tn.esprit.medivault.notification.repository.PreferenceNotificationRepository;
import tn.esprit.medivault.notification.service.INotificationService;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class NotificationApiControllerTest {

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
    private RabbitTemplate rabbitTemplate;
    @MockitoBean
    private UserClient userClient;

    private Long idPatient1;
    private Long idPatient2;

    @BeforeEach
    void setup() {
        livraisonRepository.deleteAll();
        preferenceRepository.deleteAll();
        notificationRepository.deleteAll();
        evenementConsommeRepository.deleteAll();

        idPatient1 = notificationService.creerEtDiffuser(new CreerNotificationCommand(
                "patient-ahmed", "PATIENT", CategorieNotification.WAITLIST,
                "WaitlistSlotProposed", "rendezvous-service", "Créneau libre",
                "Créneau disponible demain à 10h", PrioriteNotification.HAUTE,
                "PROPOSITION_ATTENTE", "10", "evt-1", "KEY-1", false)).id();

        idPatient2 = notificationService.creerEtDiffuser(new CreerNotificationCommand(
                "patient-autre", "PATIENT", CategorieNotification.RENDEZVOUS,
                "RendezVousConfirme", "rendezvous-service", "RDV confirmé",
                "RDV confirmé avec Dr. Karim", PrioriteNotification.NORMALE,
                "RENDEZVOUS", "20", "evt-2", "KEY-2", false)).id();

        notificationService.creerEtDiffuser(new CreerNotificationCommand(
                "ADMIN", "ADMIN", CategorieNotification.MEDICAMENT,
                "SanctionPharmacie", "medicament-service", "Sanction appliquée",
                "Avertissement pharmacie centrale", PrioriteNotification.CRITIQUE,
                "PHARMACIE", "pharmacie-centrale", "evt-3", "KEY-3", false));
    }

    @Test
    void listerNotificationsPatientFiltreEtCompteurEtMarquerLue() throws Exception {
        mockMvc.perform(get("/api/notifications/destinataire/patient-ahmed")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].titre", is("Créneau libre")))
                .andExpect(jsonPath("$[0].lue", is(false)));

        mockMvc.perform(get("/api/notifications/destinataire/patient-ahmed/compteur")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(1)))
                .andExpect(jsonPath("$.nonLues", is(1)));

        mockMvc.perform(patch("/api/notifications/" + idPatient1 + "/lue")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lue", is(true)))
                .andExpect(jsonPath("$.dateLecture", notNullValue()));

        mockMvc.perform(get("/api/notifications/destinataire/patient-ahmed")
                        .param("nonLuesSeulement", "true")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/notifications/destinataire/patient-ahmed/historique")
                        .param("page", "0")
                        .param("size", "10")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.totalElements", is(1)));
    }

    @Test
    void controleAccesParProprietaireEtRoleAdmin() throws Exception {
        // Un patient ne peut pas lire les notifications d'un autre patient
        mockMvc.perform(get("/api/notifications/destinataire/patient-autre")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isForbidden());

        // Un patient ne peut pas marquer lue une notification d'un autre patient
        mockMvc.perform(patch("/api/notifications/" + idPatient2 + "/lue")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isForbidden());

        // Un patient ne peut pas consulter la vue globale admin
        mockMvc.perform(get("/api/notifications")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isForbidden());

        // L'administrateur voit l'ensemble des notifications + le flux ADMIN
        mockMvc.perform(get("/api/notifications")
                        .header("X-User-Id", "admin-1")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/notifications/destinataire/admin-1")
                        .header("X-User-Id", "admin-1")
                        .header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].typeEvenement", is("SanctionPharmacie")));
    }

    @Test
    void marquerToutesLuesEtSuppressionEtStreamSse() throws Exception {
        mockMvc.perform(patch("/api/notifications/destinataire/patient-ahmed/toutes-lues")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.marqueesLues", is(1)));

        mockMvc.perform(get("/api/notifications/stream/patient-ahmed")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT")
                        .accept(MediaType.TEXT_EVENT_STREAM_VALUE))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/notifications/" + idPatient1)
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/notifications/" + idPatient1)
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isNotFound());
    }
}
