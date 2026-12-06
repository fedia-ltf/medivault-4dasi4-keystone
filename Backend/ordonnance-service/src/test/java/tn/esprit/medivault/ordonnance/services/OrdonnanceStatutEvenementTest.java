package tn.esprit.medivault.ordonnance.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import tn.esprit.medivault.ordonnance.clients.DossierClient;
import tn.esprit.medivault.ordonnance.entity.Ordonnance;
import tn.esprit.medivault.ordonnance.entity.StatutOrdonnance;
import tn.esprit.medivault.ordonnance.messaging.OrdonnanceStatutModifieEvent;
import tn.esprit.medivault.ordonnance.messaging.RabbitConfig;
import tn.esprit.medivault.ordonnance.repository.OrdonnanceRepository;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Le changement de statut par le pharmacien est publié pour dossier-service (ordonnance.statut.modifie). */
@ExtendWith(MockitoExtension.class)
class OrdonnanceStatutEvenementTest {

    @Mock private OrdonnanceRepository repository;
    @Mock private DossierClient dossierClient;
    @Mock private RabbitTemplate rabbitTemplate;
    @Mock private ApplicationEventPublisher evenements;
    @InjectMocks private OrdonnanceService service;

    private Ordonnance ordonnance() {
        Ordonnance o = new Ordonnance();
        o.setId(2L);
        o.setCode("ORD-2026-0002");
        o.setPatientId("patient-ahmed");
        o.setMedecinId("medecin-karim");
        o.setStatut(StatutOrdonnance.EN_ATTENTE_VERIFICATION);
        o.setDateEmission(LocalDate.now());
        o.setDateExpiration(LocalDate.now().plusMonths(3));
        return o;
    }

    @Test
    void pharmacienValide_evenementPublie() {
        when(repository.findById(2L)).thenReturn(Optional.of(ordonnance()));
        when(repository.save(any(Ordonnance.class))).thenAnswer(i -> i.getArgument(0));

        service.modifierStatut(2L, StatutOrdonnance.VALIDEE);

        ArgumentCaptor<OrdonnanceStatutModifieEvent> event = ArgumentCaptor.forClass(OrdonnanceStatutModifieEvent.class);
        verify(rabbitTemplate).convertAndSend(eq(RabbitConfig.EXCHANGE), eq(RabbitConfig.ROUTING_KEY_STATUT_MODIFIE), event.capture());
        assertThat(event.getValue().getOrdonnanceId()).isEqualTo(2L);
        assertThat(event.getValue().getPatientId()).isEqualTo("patient-ahmed");
        assertThat(event.getValue().getStatut()).isEqualTo("VALIDEE");
    }

    @Test
    void rabbitMqArrete_leStatutResteEnregistre() {
        when(repository.findById(2L)).thenReturn(Optional.of(ordonnance()));
        when(repository.save(any(Ordonnance.class))).thenAnswer(i -> i.getArgument(0));
        doThrow(new AmqpException("arrêté")).when(rabbitTemplate)
                .convertAndSend(anyString(), anyString(), any(Object.class));

        assertThat(service.modifierStatut(2L, StatutOrdonnance.VALIDEE).getStatut()).isEqualTo("VALIDEE");
    }
}
