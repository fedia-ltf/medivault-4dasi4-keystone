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
import tn.esprit.medivault.notification.channel.ChannelResult;
import tn.esprit.medivault.notification.channel.EmailChannelDispatcher;
import tn.esprit.medivault.notification.channel.WhatsAppChannelDispatcher;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;
import tn.esprit.medivault.notification.entity.LivraisonNotification;
import tn.esprit.medivault.notification.enums.CanalNotification;
import tn.esprit.medivault.notification.enums.StatutLivraison;
import tn.esprit.medivault.notification.event.RendezVousConfirmeEvent;
import tn.esprit.medivault.notification.messaging.NotificationStreamService;
import tn.esprit.medivault.notification.messaging.RendezvousNotificationListener;
import tn.esprit.medivault.notification.repository.EvenementConsommeRepository;
import tn.esprit.medivault.notification.repository.LivraisonNotificationRepository;
import tn.esprit.medivault.notification.repository.NotificationRepository;
import tn.esprit.medivault.notification.repository.PreferenceNotificationRepository;
import tn.esprit.medivault.notification.service.ConfidentialNotificationService;
import tn.esprit.medivault.notification.service.MultiChannelDispatcher;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class MultiChannelAndPreferencesTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private RendezvousNotificationListener rendezvousListener;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private LivraisonNotificationRepository livraisonRepository;
    @Autowired
    private PreferenceNotificationRepository preferenceRepository;
    @Autowired
    private EvenementConsommeRepository evenementConsommeRepository;
    @Autowired
    private MultiChannelDispatcher multiChannelDispatcher;
    @Autowired
    private ConfidentialNotificationService confidentialNotificationService;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;
    @MockitoBean
    private UserClient userClient;
    @MockitoBean
    private EmailChannelDispatcher emailDispatcher;
    @MockitoBean
    private WhatsAppChannelDispatcher whatsAppDispatcher;
    @MockitoBean
    private NotificationStreamService notificationStreamService;

    @BeforeEach
    void setup() {
        livraisonRepository.deleteAll();
        preferenceRepository.deleteAll();
        notificationRepository.deleteAll();
        evenementConsommeRepository.deleteAll();
        reset(userClient, emailDispatcher, whatsAppDispatcher, notificationStreamService);

        when(userClient.trouverParId("patient-ahmed")).thenReturn(new UtilisateurSummaryResponse(
                "patient-ahmed", "Ben Ali", "Ahmed", "ahmed@medivault.tn", "+21622145870", "PATIENT", true, null));
        when(userClient.trouverParId("medecin-karim")).thenReturn(new UtilisateurSummaryResponse(
                "medecin-karim", "Trabelsi", "Karim", "karim@medivault.tn", "+21622000111", "MEDECIN", true, null));
        when(emailDispatcher.envoyer(anyString(), anyString(), anyString(), anyString(), anyString(), anyList()))
                .thenReturn(ChannelResult.nonConfigure("Non configuré par défaut en test"));
        when(whatsAppDispatcher.envoyer(anyString(), anyString(), anyList()))
                .thenReturn(ChannelResult.nonConfigure("Non configuré par défaut en test"));
    }

    @Test
    void statutsIndependantsParCanal_succesWebNeValidePasEmailNiWhatsapp() throws Exception {
        when(emailDispatcher.envoyer(eq("ahmed@medivault.tn"), anyString(), anyString(), anyString(), anyString(), anyList()))
                .thenReturn(ChannelResult.ok("BREVO", "ahmed@medivault.tn"));
        when(whatsAppDispatcher.envoyer(eq("+21622145870"), anyString(), anyList()))
                .thenReturn(ChannelResult.echec("OPENWA", "+21622145870", "HTTP 503 OpenWA", true));
        when(emailDispatcher.envoyer(eq("karim@medivault.tn"), anyString(), anyString(), anyString(), anyString(), anyList()))
                .thenReturn(ChannelResult.echec("SMTP", "karim@medivault.tn", "SMTP indisponible", true));
        when(whatsAppDispatcher.envoyer(eq("+21622000111"), anyString(), anyList()))
                .thenReturn(ChannelResult.ok("OPENWA", "+21622000111"));

        rendezvousListener.onRendezVousConfirme(
                new RendezVousConfirmeEvent(101L, "patient-ahmed", "medecin-karim", "MEDECIN", null,
                        LocalDateTime.now().plusDays(1)),
                "mc-msg-1");

        var notifPatient = notificationRepository.findPourDestinataire("patient-ahmed", false, false, null).get(0);
        assertThat(notifPatient.getStatutWeb()).isEqualTo(StatutLivraison.SENT);
        assertThat(notifPatient.getStatutEmailCanal()).isEqualTo(StatutLivraison.SENT);
        assertThat(notifPatient.getStatutWhatsapp()).isEqualTo(StatutLivraison.FAILED);

        mockMvc.perform(get("/api/notifications/" + notifPatient.getId() + "/livraisons")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[?(@.canal=='WEB')].statut").value(org.hamcrest.Matchers.contains("SENT")))
                .andExpect(jsonPath("$[?(@.canal=='EMAIL')].statut").value(org.hamcrest.Matchers.contains("SENT")))
                .andExpect(jsonPath("$[?(@.canal=='WHATSAPP')].statut").value(org.hamcrest.Matchers.contains("FAILED")));

        // Relance manuelle WhatsApp une fois OpenWA revenu -> passe SENT sans toucher aux autres canaux
        when(whatsAppDispatcher.envoyer(eq("+21622145870"), anyString(), anyList()))
                .thenReturn(ChannelResult.ok("OPENWA", "+21622145870"));

        mockMvc.perform(post("/api/notifications/" + notifPatient.getId() + "/livraisons/WHATSAPP/relancer")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canal", is("WHATSAPP")))
                .andExpect(jsonPath("$.statut", is("SENT")))
                .andExpect(jsonPath("$.tentatives", is(2)));

        // Rejeu RabbitMQ du même message : aucun doublon de notification ni de livraison
        rendezvousListener.onRendezVousConfirme(
                new RendezVousConfirmeEvent(101L, "patient-ahmed", "medecin-karim", "MEDECIN", null,
                        LocalDateTime.now().plusDays(1)),
                "mc-msg-1");
        assertThat(notificationRepository.findPourDestinataire("patient-ahmed", false, false, null)).hasSize(1);
        assertThat(livraisonRepository.findByNotificationIdOrderByCanalAsc(notifPatient.getId())).hasSize(3);
    }

    @Test
    void preferencesUtilisateurEtConsentementWhatsappEtRbac() throws Exception {
        // Un autre patient ne peut pas modifier les préférences de patient-ahmed
        mockMvc.perform(put("/api/notifications/preferences/patient-ahmed")
                        .header("X-User-Id", "patient-autre")
                        .header("X-User-Role", "PATIENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"typeEvenement":"*","webActif":true,"emailActif":true,"whatsappActif":false,"consentementWhatsapp":false}
                                """))
                .andExpect(status().isForbidden());

        // patient-ahmed désactive le consentement WhatsApp globalement
        mockMvc.perform(put("/api/notifications/preferences/patient-ahmed")
                        .header("X-User-Id", "patient-ahmed")
                        .header("X-User-Role", "PATIENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"typeEvenement":"*","webActif":true,"emailActif":true,"whatsappActif":false,"consentementWhatsapp":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consentementWhatsapp", is(false)));

        when(emailDispatcher.envoyer(anyString(), anyString(), anyString(), anyString(), anyString(), anyList()))
                .thenReturn(ChannelResult.ok("SMTP", "ahmed@medivault.tn"));

        rendezvousListener.onRendezVousConfirme(
                new RendezVousConfirmeEvent(102L, "patient-ahmed", "medecin-karim", "MEDECIN", null,
                        LocalDateTime.now().plusDays(2)),
                "pref-msg-1");

        var notif = notificationRepository.findPourDestinataire("patient-ahmed", false, false, null).get(0);
        assertThat(notif.getStatutWeb()).isEqualTo(StatutLivraison.SENT);
        assertThat(notif.getStatutEmailCanal()).isEqualTo(StatutLivraison.SENT);
        assertThat(notif.getStatutWhatsapp()).isEqualTo(StatutLivraison.DISABLED);
        verify(whatsAppDispatcher, never()).envoyer(eq("+21622145870"), anyString(), anyList());
    }

    @Test
    void retrySchedulerRelanceSeulementLesLivraisonsRetentablesEtSArreteAMaxTentatives() {
        when(emailDispatcher.envoyer(eq("ahmed@medivault.tn"), anyString(), anyString(), anyString(), anyString(), anyList()))
                .thenReturn(ChannelResult.echec("SMTP", "ahmed@medivault.tn", "Timeout SMTP", true));
        when(whatsAppDispatcher.envoyer(eq("+21622145870"), anyString(), anyList()))
                .thenReturn(ChannelResult.nonConfigure("Aucun fournisseur WhatsApp configuré"));

        rendezvousListener.onRendezVousConfirme(
                new RendezVousConfirmeEvent(103L, "patient-ahmed", "medecin-karim", "MEDECIN", null,
                        LocalDateTime.now().plusDays(3)),
                "retry-msg-1");

        var notif = notificationRepository.findPourDestinataire("patient-ahmed", false, false, null).get(0);
        LivraisonNotification emailLivraison = livraisonRepository
                .findByNotificationIdAndCanal(notif.getId(), CanalNotification.EMAIL).orElseThrow();
        LivraisonNotification waLivraison = livraisonRepository
                .findByNotificationIdAndCanal(notif.getId(), CanalNotification.WHATSAPP).orElseThrow();

        // SMTP transitoire -> prochaineTentative planifiée ; WhatsApp non configuré -> aucune relance inutile
        assertThat(emailLivraison.getStatut()).isEqualTo(StatutLivraison.FAILED);
        assertThat(emailLivraison.getProchaineTentative()).isNotNull();
        assertThat(waLivraison.getStatut()).isEqualTo(StatutLivraison.FAILED);
        assertThat(waLivraison.getProchaineTentative()).isNull();

        // Simuler l'échéance atteinte et la reprise du fournisseur SMTP
        emailLivraison.setProchaineTentative(LocalDateTime.now().minusSeconds(1));
        livraisonRepository.save(emailLivraison);
        when(emailDispatcher.envoyer(eq("ahmed@medivault.tn"), anyString(), anyString(), anyString(), anyString(), anyList()))
                .thenReturn(ChannelResult.ok("SMTP", "ahmed@medivault.tn"));

        var aRelancer = livraisonRepository.findARelancer(StatutLivraison.FAILED, LocalDateTime.now());
        assertThat(aRelancer).extracting(LivraisonNotification::getCanal).containsExactly(CanalNotification.EMAIL);
        multiChannelDispatcher.relancerPourScheduler(aRelancer.get(0));

        var apresRetry = livraisonRepository.findByNotificationIdAndCanal(notif.getId(), CanalNotification.EMAIL).orElseThrow();
        assertThat(apresRetry.getStatut()).isEqualTo(StatutLivraison.SENT);
        assertThat(apresRetry.getTentatives()).isEqualTo(2);
    }

    @Test
    void envoiConfidentielMotDePasseNEstNiHistoriseNiDiffuseSse() {
        when(emailDispatcher.envoyer(eq("ahmed@medivault.tn"), eq("Ahmed"), contains("réinitialisation"),
                contains("secret-token-xyz"), contains("secret-token-xyz"), anyList()))
                .thenReturn(ChannelResult.ok("BREVO", "ahmed@medivault.tn"));

        ChannelResult res = confidentialNotificationService.envoyerLienReinitialisation(
                "EMAIL", "ahmed@medivault.tn", "+21622145870", "Ahmed",
                "http://localhost:4200/reinitialiser-mot-de-passe?token=secret-token-xyz", 30);

        assertThat(res.succes()).isTrue();
        assertThat(notificationRepository.count()).isZero();
        assertThat(livraisonRepository.count()).isZero();
        verify(notificationStreamService, never()).diffuser(any());
        verify(whatsAppDispatcher, never()).envoyer(anyString(), anyString(), anyList());
    }
}
