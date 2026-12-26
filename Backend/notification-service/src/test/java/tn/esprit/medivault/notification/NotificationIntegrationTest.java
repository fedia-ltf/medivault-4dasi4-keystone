package tn.esprit.medivault.notification;

import tn.esprit.medivault.notification.dto.UtilisateurSummaryResponse;
import com.rabbitmq.client.Channel;
import org.aopalliance.aop.Advice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.MessageListenerContainer;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareMessageListener;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tn.esprit.medivault.notification.client.UserClient;
import tn.esprit.medivault.notification.dto.CreerNotificationCommand;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.enums.PrioriteNotification;
import tn.esprit.medivault.notification.event.*;
import tn.esprit.medivault.notification.messaging.*;
import tn.esprit.medivault.notification.repository.EvenementConsommeRepository;
import tn.esprit.medivault.notification.repository.LivraisonNotificationRepository;
import tn.esprit.medivault.notification.repository.NotificationRepository;
import tn.esprit.medivault.notification.repository.PreferenceNotificationRepository;
import tn.esprit.medivault.notification.service.INotificationService;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
class NotificationIntegrationTest {

    @Autowired
    private RendezvousNotificationListener rendezvousListener;
    @Autowired
    private AnalyseNotificationListener analyseListener;
    @Autowired
    private MedicamentNotificationListener medicamentListener;
    @Autowired
    private SoinDomicileNotificationListener soinListener;
    @Autowired
    private OrdonnanceUserNotificationListener ordonnanceUserListener;
    @Autowired
    private NotificationStreamService notificationStreamService;
    @Autowired
    private RabbitListenerEndpointRegistry listenerEndpointRegistry;

    @MockitoSpyBean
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

    @BeforeEach
    void nettoyer() {
        livraisonRepository.deleteAll();
        preferenceRepository.deleteAll();
        notificationRepository.deleteAll();
        evenementConsommeRepository.deleteAll();
        reset(rabbitTemplate, userClient, notificationService);
    }

    @Test
    void consommeTousLesEvenementsMetierAvecDestinatairesEtPrioritesCorrects() {
        LocalDateTime now = LocalDateTime.now();

        ordonnanceUserListener.onUtilisateurCree(
                new UtilisateurCreeEvent("patient-ahmed", "PATIENT", "Ben Ali", "Ahmed"), "u-1");
        ordonnanceUserListener.onOrdonnanceCreee(
                new OrdonnanceCreeeEvent(10L, "ORD-2026-01", "patient-ahmed", "medecin-karim", LocalDate.now()), "o-1");

        analyseListener.onAnalyseAffectee(
                new AnalyseAffecteeEvent(20L, "patient-ahmed", "medecin-karim", "labo-biolab", "NFS", 30L, now), "a-1");
        analyseListener.onResultatDisponible(
                new ResultatDisponibleEvent(20L, "patient-ahmed", "medecin-karim", "labo-biolab", "NFS", now), "a-2");

        medicamentListener.onSanctionPharmacie(
                new SanctionPharmacieEvent("pharmacie-centrale", "SUSPENSION", "Dépassement quota", now), "m-1");
        medicamentListener.onQuotaBientotEpuise(
                new QuotaBientotEpuiseEvent("pharmacie-centrale", 5L, "Morphine", 85, 15, now), "m-2");

        soinListener.onSoinRealise(
                new SoinRealiseEvent(40L, "patient-ahmed", "pharmacie-centrale", "pharm-1", "Inf. Nadia",
                        "Injection", now, "12/8", 1.05, true, "10mg", "RAS"), "s-1");
        soinListener.onAlerteMesure(
                new AlerteMesureEvent(41L, "patient-ahmed", "medecin-karim", "19/11", 3.2, "CRITIQUE", now), "s-2");

        rendezvousListener.onRendezVousConfirme(
                new RendezVousConfirmeEvent(50L, "patient-ahmed", "medecin-karim", "MEDECIN", null, now.plusDays(1)), "r-1");
        rendezvousListener.onRendezVousAnnule(
                new RendezVousAnnuleEvent(51L, "patient-ahmed", "medecin-karim", "MEDECIN", null), "r-2");

        rendezvousListener.onWaitlistJoined(new WaitlistJoinedEvent(
                UUID.randomUUID(), 60L, "patient-ahmed", "medecin-karim", "MEDECIN",
                LocalDate.now(), LocalDate.now().plusDays(10), Set.of(DayOfWeek.MONDAY),
                LocalTime.of(9, 0), LocalTime.of(12, 0), now), "w-1");
        rendezvousListener.onWaitlistProposed(new WaitlistSlotProposedEvent(
                UUID.randomUUID(), 60L, 61L, 62L, "patient-ahmed", "medecin-karim", "MEDECIN",
                now.plusDays(2), now.plusDays(2).plusMinutes(30), now.plusMinutes(15),
                "Un créneau s'est libéré."), "w-2");
        rendezvousListener.onWaitlistAccepted(new WaitlistSlotAcceptedEvent(
                UUID.randomUUID(), 60L, 61L, 62L, 63L, "patient-ahmed", "medecin-karim", now.plusDays(2)), "w-3");
        rendezvousListener.onWaitlistRejected(new WaitlistSlotRejectedEvent(
                UUID.randomUUID(), 60L, 64L, 65L, "patient-ahmed", "medecin-karim", now), "w-4");
        rendezvousListener.onWaitlistExpired(new WaitlistSlotExpiredEvent(
                UUID.randomUUID(), 60L, 66L, 67L, "patient-ahmed", "medecin-karim", now), "w-5");

        rendezvousListener.onIndisponibiliteCreee(new IndisponibiliteCreeeEvent(
                UUID.randomUUID(), 70L, "medecin-karim", "MEDECIN", now.plusDays(3), now.plusDays(4),
                "Congrès", 8, 2), "i-1");
        rendezvousListener.onIndisponibiliteAnnulee(new IndisponibiliteAnnuleeEvent(
                UUID.randomUUID(), 70L, "medecin-karim", now.plusDays(3), now.plusDays(4), 8), "i-2");
        rendezvousListener.onRendezVousAReprogrammer(new RendezVousAReprogrammerEvent(
                UUID.randomUUID(), 52L, 70L, "patient-ahmed", "medecin-karim", "MEDECIN",
                now.plusDays(3), now.plusDays(3).plusMinutes(30), "Congrès", null), "i-3");
        rendezvousListener.onRendezVousReprogramme(new RendezVousReprogrammeEvent(
                UUID.randomUUID(), 52L, 53L, "patient-ahmed", "medecin-karim", 1L, 2L,
                now.plusDays(5), now.plusDays(5).plusMinutes(30)), "i-4");
        rendezvousListener.onRendezVousReprogrammationRefusee(new RendezVousReprogrammationRefuseeEvent(
                UUID.randomUUID(), 54L, 70L, "patient-ahmed", "medecin-karim", "MEDECIN",
                now.plusDays(3), now.plusDays(3).plusMinutes(30), now), "i-5");

        // 20 types d'événements uniques enregistrés
        assertThat(evenementConsommeRepository.count()).isEqualTo(20);

        // Vérifications ciblées par destinataire et priorité
        var notifsPatient = notificationService.listerPourDestinataire("patient-ahmed", false, false, null);
        assertThat(notifsPatient).hasSize(15);

        var notifsLabo = notificationService.listerPourDestinataire("labo-biolab", false, false, CategorieNotification.ANALYSE);
        assertThat(notifsLabo).hasSize(1);
        assertThat(notifsLabo.get(0).priorite()).isEqualTo(PrioriteNotification.HAUTE);

        var notifsMedecin = notificationService.listerPourDestinataire("medecin-karim", false, false, null);
        assertThat(notifsMedecin.stream().anyMatch(n ->
                n.typeEvenement().equals("AlerteMesure") && n.priorite() == PrioriteNotification.CRITIQUE)).isTrue();
        assertThat(notifsMedecin.stream().anyMatch(n ->
                n.typeEvenement().equals("RendezVousReprogrammationRefusee")
                        && n.priorite() == PrioriteNotification.HAUTE)).isTrue();

        var notifsAdmin = notificationService.listerPourDestinataire("admin-1", true, false, CategorieNotification.MEDICAMENT);
        assertThat(notifsAdmin).hasSize(2);
        assertThat(notifsAdmin.stream().anyMatch(n ->
                n.typeEvenement().equals("SanctionPharmacie") && n.priorite() == PrioriteNotification.CRITIQUE)).isTrue();
    }

    @Test
    void quotaRedistribue_previentLePharmacienUneSeuleFois() {
        var event = new tn.esprit.medivault.notification.event.QuotaRedistribueEvent(
                7L, "pharmacie-centrale", 5L, "Morphine", 40, 90, "Fermeture de la pharmacie 2", LocalDateTime.now());
        medicamentListener.onQuotaRedistribue(event, "qr-1");
        medicamentListener.onQuotaRedistribue(event, "qr-1");   // même message reçu deux fois

        var notifs = notificationService.listerPourDestinataire("pharmacie-centrale", false, false, CategorieNotification.MEDICAMENT);
        assertThat(notifs).hasSize(1);
        assertThat(notifs.get(0).typeEvenement()).isEqualTo("QuotaRedistribue");
        assertThat(notifs.get(0).message()).contains("40").contains("90").contains("Morphine");
    }

    @Test
    void concurrenceSimultaneeIdempotenceCreeUneSeuleNotificationSansDlq() throws Exception {
        UUID eventId = UUID.randomUUID();
        WaitlistSlotProposedEvent event = new WaitlistSlotProposedEvent(
                eventId, 11L, 22L, 33L, "patient-concurrent", "medecin-karim", "MEDECIN",
                LocalDateTime.now().plusDays(2), LocalDateTime.now().plusDays(2).plusMinutes(30),
                LocalDateTime.now().plusMinutes(15), "Créneau prioritaire disponible");

        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<?>> futures = new java.util.ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final String msgId = "msg-conc-" + i;
            futures.add(pool.submit(() -> {
                startLatch.await();
                rendezvousListener.onWaitlistProposed(event, msgId);
                return null;
            }));
        }

        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(evenementConsommeRepository.findById("WAITLIST_PROPOSED:" + eventId)).isPresent();
        assertThat(notificationRepository.findPourDestinataire("patient-concurrent", false, false, null)).hasSize(1);
        verify(rabbitTemplate, never()).send(anyString(), anyString(), any(Message.class));
    }

    @Test
    void rollbackMetierAnnuleAussiEvenementConsommeEtPermetRetry() {
        UUID eventId = UUID.randomUUID();
        RendezVousAReprogrammerEvent event = new RendezVousAReprogrammerEvent(
                eventId, 99L, 12L, "patient-retry", "medecin-karim", "MEDECIN",
                LocalDateTime.now().plusDays(2), LocalDateTime.now().plusDays(2).plusMinutes(30),
                "Urgence", "Votre RDV doit être reprogrammé");

        doThrow(new RuntimeException("Erreur base transitoire"))
                .doCallRealMethod()
                .when(notificationService).creerEtDiffuser(any(CreerNotificationCommand.class));

        assertThatThrownBy(() -> rendezvousListener.onRendezVousAReprogrammer(event, "msg-retry-1"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Erreur base transitoire");

        // Atomicité : aucune entrée résiduelle dans evenements_consommes ni notifications
        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_A_REPROGRAMMER:" + eventId)).isFalse();
        assertThat(notificationRepository.count()).isZero();

        // Retry : doit aboutir proprement
        rendezvousListener.onRendezVousAReprogrammer(event, "msg-retry-1");

        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_A_REPROGRAMMER:" + eventId)).isTrue();
        assertThat(notificationRepository.findPourDestinataire("patient-retry", false, false, null)).hasSize(1);
    }

    @Test
    void messageJsonCorrompuEstRedirigeVersNotificationDlqApresRetries() throws Throwable {
        MessageListenerContainer container = listenerEndpointRegistry.getListenerContainers().stream()
                .findFirst()
                .orElseThrow();
        assertThat(container).isInstanceOf(SimpleMessageListenerContainer.class);
        SimpleMessageListenerContainer simpleContainer = (SimpleMessageListenerContainer) container;

        ChannelAwareMessageListener listener = (ChannelAwareMessageListener) simpleContainer.getMessageListener();
        Advice[] adviceChain = (Advice[]) ReflectionTestUtils.getField(simpleContainer, "adviceChain");
        assertThat(adviceChain).isNotNull().isNotEmpty();

        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setReceivedExchange("medivault.events");
        props.setReceivedRoutingKey("waitlist.proposed");
        props.setConsumerQueue("notification.waitlist-proposed");
        Message corruptMessage = new Message("{payload-corrompu".getBytes(StandardCharsets.UTF_8), props);

        Channel mockChannel = mock(Channel.class);
        ChannelAwareMessageListener spyListener = spy(listener);

        interface ContainerInvoker {
            void invoke(Channel channel, Message message) throws Exception;
        }
        ContainerInvoker invoker = (ch, msg) -> spyListener.onMessage(msg, ch);
        ProxyFactory proxyFactory = new ProxyFactory(invoker);
        for (Advice advice : adviceChain) {
            proxyFactory.addAdvice(advice);
        }
        ContainerInvoker proxied = (ContainerInvoker) proxyFactory.getProxy();

        proxied.invoke(mockChannel, corruptMessage);

        verify(spyListener, times(3)).onMessage(corruptMessage, mockChannel);
        verify(rabbitTemplate, times(1)).send(
                eq("notification.dlx"),
                eq("notification.dlq"),
                argThat((Message msg) ->
                        new String(msg.getBody(), StandardCharsets.UTF_8).equals("{payload-corrompu")
                                && msg.getMessageProperties().getHeaders().containsKey("x-exception-message")));
        assertThat(evenementConsommeRepository.count()).isZero();
        assertThat(notificationRepository.count()).isZero();
    }

    @Test
    void abonnementSseRecoitNotificationApresCommit() {
        SseEmitter emitter = notificationStreamService.abonner("patient-sse", false);
        assertThat(emitter).isNotNull();

        rendezvousListener.onWaitlistProposed(new WaitlistSlotProposedEvent(
                UUID.randomUUID(), 1L, 2L, 3L, "patient-sse", "medecin-karim", "MEDECIN",
                LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusMinutes(30),
                LocalDateTime.now().plusMinutes(15), "Créneau SSE test"), "sse-1");

        var list = notificationService.listerPourDestinataire("patient-sse", false, true, null);
        assertThat(list).hasSize(1);
    }

    @Test
    void reutilisationRendezVousIdAvecMessageIdsDistinctsCreeNotificationsDistinctes() {
        LocalDateTime dateSlot = LocalDateTime.now().plusDays(2);
        Long rdvIdReutilise = 77L;

        String confMsg1 = UUID.randomUUID().toString();
        String annMsg1 = UUID.randomUUID().toString();
        String confMsg2 = UUID.randomUUID().toString();
        String annMsg2 = UUID.randomUUID().toString();

        rendezvousListener.onRendezVousConfirme(
                new RendezVousConfirmeEvent(rdvIdReutilise, "patient-1", "medecin-karim", "MEDECIN", null, dateSlot),
                confMsg1);
        rendezvousListener.onRendezVousAnnule(
                new RendezVousAnnuleEvent(rdvIdReutilise, "patient-1", "medecin-karim", "MEDECIN", null),
                annMsg1);
        rendezvousListener.onRendezVousConfirme(
                new RendezVousConfirmeEvent(rdvIdReutilise, "patient-2", "medecin-karim", "MEDECIN", null, dateSlot),
                confMsg2);
        rendezvousListener.onRendezVousAnnule(
                new RendezVousAnnuleEvent(rdvIdReutilise, "patient-2", "medecin-karim", "MEDECIN", null),
                annMsg2);

        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_CONFIRME:MSG:" + confMsg1)).isTrue();
        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_ANNULE:MSG:" + annMsg1)).isTrue();
        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_CONFIRME:MSG:" + confMsg2)).isTrue();
        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_ANNULE:MSG:" + annMsg2)).isTrue();

        var notifsP1 = notificationService.listerPourDestinataire("patient-1", false, false, null);
        var notifsP2 = notificationService.listerPourDestinataire("patient-2", false, false, null);
        var notifsMed = notificationService.listerPourDestinataire("medecin-karim", false, false, null);

        assertThat(notifsP1).hasSize(2);
        assertThat(notifsP2).hasSize(2);
        assertThat(notifsMed).hasSize(4);
        assertThat(notifsP1).extracting(n -> n.eventId()).containsExactlyInAnyOrder(confMsg1, annMsg1);
        assertThat(notifsP2).extracting(n -> n.eventId()).containsExactlyInAnyOrder(confMsg2, annMsg2);
    }

    @Test
    void retryEtConcurrenceMemeMessageIdRendezVousConfirmeNeCreentAucunDoublon() throws Exception {
        String msgIdRetry = UUID.randomUUID().toString();
        RendezVousConfirmeEvent event = new RendezVousConfirmeEvent(
                88L, "patient-retry-rdv", "medecin-karim", "MEDECIN", null, LocalDateTime.now().plusDays(1));

        // 1) Échec transitoire simulé -> rollback complet (clé + notifications)
        doThrow(new RuntimeException("Panne temporaire"))
                .doCallRealMethod()
                .when(notificationService).creerEtDiffuser(any(CreerNotificationCommand.class));

        assertThatThrownBy(() -> rendezvousListener.onRendezVousConfirme(event, msgIdRetry))
                .isInstanceOf(RuntimeException.class);

        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_CONFIRME:MSG:" + msgIdRetry)).isFalse();
        assertThat(notificationRepository.findPourDestinataire("patient-retry-rdv", false, false, null)).isEmpty();

        // 2) Retry + doublon concurrent avec le même messageId -> 1 seule notification patient créée
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch latch = new CountDownLatch(1);
        List<Future<?>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                latch.await();
                rendezvousListener.onRendezVousConfirme(event, msgIdRetry);
                return null;
            }));
        }
        latch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_CONFIRME:MSG:" + msgIdRetry)).isTrue();
        assertThat(notificationRepository.findPourDestinataire("patient-retry-rdv", false, false, null)).hasSize(1);
        assertThat(notificationRepository.findPourDestinataire("medecin-karim", false, false, null)).hasSize(1);
    }

    @Test
    void fallbackSansMessageIdConserveIdempotenceParRendezVousId() {
        RendezVousConfirmeEvent event = new RendezVousConfirmeEvent(
                91L, "patient-fallback", "medecin-karim", "MEDECIN", null, LocalDateTime.now().plusDays(1));

        rendezvousListener.onRendezVousConfirme(event, null);
        rendezvousListener.onRendezVousConfirme(event, "   ");

        assertThat(evenementConsommeRepository.existsById("RENDEZVOUS_CONFIRME:91")).isTrue();
        assertThat(notificationRepository.findPourDestinataire("patient-fallback", false, false, null)).hasSize(1);
    }

    @Test
    void planSuiviCreePrevientLePatientEtLaPharmacie() {
        when(userClient.trouverParId("pharmacie-centrale")).thenReturn(new UtilisateurSummaryResponse(
                "pharmacie-centrale", "Mansour", "Sami", "pharmacie.centrale@medivault.tn", "PHARMACIEN", true,
                "Pharmacie Centrale"));

        soinListener.onPlanSuiviCree(new PlanSuiviCreeEvent(7L, "patient-plan", "medecin-karim", "pharmacie-centrale",
                "GLYCEMIE", "HEBDOMADAIRE", LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 28),
                LocalTime.of(10, 0), "8 rue Ibn Khaldoun, Ariana", 4), "plan-1");

        var patient = notificationService.listerPourDestinataire("patient-plan", false, false, null);
        assertThat(patient).hasSize(1);
        assertThat(patient.get(0).categorie()).isEqualTo(CategorieNotification.SOIN_DOMICILE);
        assertThat(patient.get(0).titre()).isEqualTo("Nouveau suivi à domicile prescrit");
        assertThat(patient.get(0).message()).contains("glycémie", "chaque semaine à 10:00", "Pharmacie Centrale",
                "8 rue Ibn Khaldoun");

        var pharmacie = notificationService.listerPourDestinataire("pharmacie-centrale", false, false, null);
        assertThat(pharmacie).hasSize(1);
        assertThat(pharmacie.get(0).priorite()).isEqualTo(PrioriteNotification.HAUTE);
    }

    @Test
    void infirmierAffectePrevientLePatientEtLeMedecinDuSuivi() {
        when(userClient.trouverParId("pharmacie-centrale")).thenReturn(new UtilisateurSummaryResponse(
                "pharmacie-centrale", "Mansour", "Sami", "pharmacie.centrale@medivault.tn", "PHARMACIEN", true,
                "Pharmacie Centrale"));
        when(userClient.trouverParId("patient-affecte")).thenReturn(new UtilisateurSummaryResponse(
                "patient-affecte", "Ben Ali", "Ahmed", "ahmed.benali@medivault.tn", "PATIENT", true));

        soinListener.onInfirmierAffecte(new InfirmierAffecteEvent(42L, "patient-affecte", "medecin-affecte",
                "pharmacie-centrale", "GLYCEMIE", LocalDateTime.of(2026, 12, 17, 10, 0), "8 rue Ibn Khaldoun, Ariana",
                "Sonia Ben Ali", "+216 22 333 444"), "aff-1");

        var patient = notificationService.listerPourDestinataire("patient-affecte", false, false, null);
        assertThat(patient).hasSize(1);
        assertThat(patient.get(0).titre()).isEqualTo("Soin à domicile confirmé");
        assertThat(patient.get(0).message()).contains("Pharmacie Centrale", "glycémie", "17/12/2026 à 10:00",
                "Sonia Ben Ali", "+216 22 333 444", "8 rue Ibn Khaldoun");

        var medecin = notificationService.listerPourDestinataire("medecin-affecte", false, false, null);
        assertThat(medecin).hasSize(1);
        assertThat(medecin.get(0).message()).contains("Ahmed Ben Ali");
    }

    @Test
    void ordonnanceAnnulee_previentLePatient() {
        ordonnanceUserListener.onOrdonnanceAnnulee(new tn.esprit.medivault.notification.event.OrdonnanceAnnuleeEvent(
                12L, "ORD-2026-0012", "patient-annule", "medecin-karim", "Erreur de posologie",
                LocalDateTime.of(2026, 12, 14, 20, 50)), "ann-1");

        var patient = notificationService.listerPourDestinataire("patient-annule", false, false, null);
        assertThat(patient).hasSize(1);
        assertThat(patient.get(0).titre()).isEqualTo("Ordonnance annulée");
        assertThat(patient.get(0).message()).contains("ORD-2026-0012", "medecin-karim", "Erreur de posologie");
    }

    @Test
    void visiteDemandee_previentLePharmacien() {
        when(userClient.trouverParId("patient-demande")).thenReturn(new UtilisateurSummaryResponse(
                "patient-demande", "Ben Ali", "Ahmed", "ahmed.benali@medivault.tn", "PATIENT", true));

        soinListener.onVisiteDemandee(new VisiteDemandeeEvent(43L, "patient-demande", "pharmacie-demande",
                "INJECTION", LocalDateTime.of(2026, 12, 18, 9, 30), "8 rue Ibn Khaldoun, Ariana", "Insuline 10 UI"), "dem-1");

        var pharmacien = notificationService.listerPourDestinataire("pharmacie-demande", false, false, null);
        assertThat(pharmacien).hasSize(1);
        assertThat(pharmacien.get(0).titre()).isEqualTo("Nouvelle demande de soin à domicile");
        assertThat(pharmacien.get(0).message()).contains("Ahmed Ben Ali", "injection (Insuline 10 UI)",
                "18/12/2026 à 09:30", "8 rue Ibn Khaldoun");
    }
}
