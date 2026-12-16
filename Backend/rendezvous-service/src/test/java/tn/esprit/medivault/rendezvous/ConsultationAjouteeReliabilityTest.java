package tn.esprit.medivault.rendezvous;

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
import tn.esprit.medivault.rendezvous.client.AnalyseClient;
import tn.esprit.medivault.rendezvous.client.UserClient;
import tn.esprit.medivault.rendezvous.dto.CreneauRequest;
import tn.esprit.medivault.rendezvous.dto.CreneauResponse;
import tn.esprit.medivault.rendezvous.dto.RendezVousRequest;
import tn.esprit.medivault.rendezvous.dto.RendezVousResponse;
import tn.esprit.medivault.rendezvous.enums.StatutRdv;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;
import tn.esprit.medivault.rendezvous.event.ConsultationAjouteeEvent;
import tn.esprit.medivault.rendezvous.messaging.ConsultationAjouteeListener;
import tn.esprit.medivault.rendezvous.repository.*;
import tn.esprit.medivault.rendezvous.service.IRendezvousService;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.listener.simple.retry.initial-interval=50",
        "spring.rabbitmq.listener.simple.retry.max-interval=100"
})
class ConsultationAjouteeReliabilityTest {

    @Autowired
    private ConsultationAjouteeListener consultationAjouteeListener;

    @Autowired
    private RabbitListenerEndpointRegistry listenerEndpointRegistry;

    @MockitoSpyBean
    private IRendezvousService rendezvousService;

    @Autowired
    private EvenementConsommeRepository evenementConsommeRepository;

    @Autowired
    private CreneauRepository creneauRepository;

    @Autowired
    private RendezVousRepository rendezVousRepository;

    @Autowired
    private DemandeAttenteRepository demandeAttenteRepository;

    @Autowired
    private PropositionAttenteRepository propositionAttenteRepository;

    @Autowired
    private NotificationAttenteRepository notificationAttenteRepository;

    @Autowired
    private IndisponibiliteRepository indisponibiliteRepository;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @MockitoBean
    private UserClient userClient;

    @MockitoBean
    private AnalyseClient analyseClient;

    @BeforeEach
    void nettoyer() {
        evenementConsommeRepository.deleteAll();
        notificationAttenteRepository.deleteAll();
        propositionAttenteRepository.deleteAll();
        demandeAttenteRepository.deleteAll();
        rendezVousRepository.deleteAll();
        creneauRepository.deleteAll();
        indisponibiliteRepository.deleteAll();
        reset(rabbitTemplate, userClient, analyseClient, rendezvousService);
    }

    @Test
    void rollbackMetierAnnuleAussiEvenementConsommeEtPermetNouvelleTentative() {
        LocalDate demain = LocalDate.now().plusDays(1);
        CreneauResponse cr = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(demain, LocalTime.of(10, 0)),
                LocalDateTime.of(demain, LocalTime.of(10, 30))));
        RendezVousResponse rdv = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-1", cr.getId(), "Consultation", null, null));

        ConsultationAjouteeEvent event = new ConsultationAjouteeEvent(
                501L, "patient-1", "medecin-sami", List.of(), LocalDateTime.now());

        // Simuler une erreur technique transitoire lors de la 1ère tentative
        doThrow(new RuntimeException("Erreur transitoire simulée"))
                .doCallRealMethod()
                .when(rendezvousService).traiterConsultationAjoutee(501L, "patient-1", "medecin-sami");

        assertThatThrownBy(() -> consultationAjouteeListener.onConsultationAjoutee(event, "msg-501"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Erreur transitoire simulée");

        // Atomicité : la clé d'idempotence ne doit PAS rester enregistrée après rollback
        assertThat(evenementConsommeRepository.existsById("CONSULTATION_AJOUTEE:501")).isFalse();
        assertThat(rendezVousRepository.findById(rdv.getId()).orElseThrow().getStatut()).isEqualTo(StatutRdv.CONFIRME);

        // 2e tentative (retry) : doit réussir et clôturer le RDV
        consultationAjouteeListener.onConsultationAjoutee(event, "msg-501");

        assertThat(evenementConsommeRepository.existsById("CONSULTATION_AJOUTEE:501")).isTrue();
        assertThat(rendezVousRepository.findById(rdv.getId()).orElseThrow().getStatut()).isEqualTo(StatutRdv.TERMINE);
    }

    @Test
    void verificationRendezVousConfirme_trouveLeRdv_puis404ApresConsultation() {
        LocalDate demain = LocalDate.now().plusDays(1);
        CreneauResponse cr = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(demain, LocalTime.of(11, 0)),
                LocalDateTime.of(demain, LocalTime.of(11, 30))));
        RendezVousResponse rdv = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-2", cr.getId(), "Consultation", null, null));

        // Appel synchrone de dossier-service : le rendez-vous confirmé est retrouvé
        assertThat(rendezvousService.getDernierRendezVousConfirme("patient-2", "medecin-sami").getId())
                .isEqualTo(rdv.getId());

        // Aucun rendez-vous avec un autre médecin -> 404
        assertThatThrownBy(() -> rendezvousService.getDernierRendezVousConfirme("patient-2", "medecin-autre"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("Aucun rendez-vous confirmé");

        // Une fois la consultation faite, le rendez-vous passe TERMINE : il ne peut plus servir
        rendezvousService.traiterConsultationAjoutee(777L, "patient-2", "medecin-sami");
        assertThatThrownBy(() -> rendezvousService.getDernierRendezVousConfirme("patient-2", "medecin-sami"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);

        // ordonnance-service retrouve le rendez-vous à partir de la consultation 777
        RendezVousResponse associe = rendezvousService.getRendezVousParConsultation(777L);
        assertThat(associe.getId()).isEqualTo(rdv.getId());
        assertThat(associe.getStatut()).isEqualTo(StatutRdv.TERMINE);
        assertThatThrownBy(() -> rendezvousService.getRendezVousParConsultation(778L))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("Aucun rendez-vous associé");
    }

    @Test
    void messageJsonCorrompuEstRedirigeVersDlqApresTentatives() throws Throwable {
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
        props.setReceivedRoutingKey("consultation.ajoutee");
        props.setConsumerQueue("rendezvous.consultation-ajoutee");
        Message corruptMessage = new Message("{json-corrompu".getBytes(StandardCharsets.UTF_8), props);

        Channel mockChannel = mock(Channel.class);
        ChannelAwareMessageListener spyListener = spy(listener);

        // Dans AbstractMessageListenerContainer, l'adviceChain enveloppe (Channel, Message) (args[1] == Message)
        interface ContainerInvoker {
            void invoke(Channel channel, Message message) throws Exception;
        }
        ContainerInvoker invoker = (ch, msg) -> spyListener.onMessage(msg, ch);
        ProxyFactory proxyFactory = new ProxyFactory(invoker);
        for (Advice advice : adviceChain) {
            proxyFactory.addAdvice(advice);
        }
        ContainerInvoker proxied = (ContainerInvoker) proxyFactory.getProxy();

        // Invoquer via la vraie chaîne de retry + RepublishMessageRecoverer -> DLQ
        proxied.invoke(mockChannel, corruptMessage);

        verify(spyListener, times(3)).onMessage(corruptMessage, mockChannel);
        verify(rabbitTemplate, times(1)).send(
                eq("rendezvous.dlx"),
                eq("rendezvous.consultation-ajoutee.dlq"),
                argThat((Message msg) ->
                        new String(msg.getBody(), StandardCharsets.UTF_8).equals("{json-corrompu")
                                && msg.getMessageProperties().getHeaders().containsKey("x-exception-message")));
        assertThat(evenementConsommeRepository.count()).isZero();
    }
}
