package tn.esprit.medivault.soindomicile.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.medivault.soindomicile.dto.PlanSuiviCreeEvent;
import tn.esprit.medivault.soindomicile.dto.PlanSuiviRequest;
import tn.esprit.medivault.soindomicile.entities.Frequence;
import tn.esprit.medivault.soindomicile.entities.PlanSuivi;
import tn.esprit.medivault.soindomicile.entities.TypeSoin;
import tn.esprit.medivault.soindomicile.exceptions.RegleMetierException;
import tn.esprit.medivault.soindomicile.messaging.SoinEventPublisher;
import tn.esprit.medivault.soindomicile.repositories.PlanSuiviRepository;
import tn.esprit.medivault.soindomicile.repositories.VisiteRepository;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlanSuiviServiceImplTest {

    @Mock private PlanSuiviRepository planRepo;
    @Mock private VisiteRepository visiteRepo;
    @Mock private SoinEventPublisher publisher;
    @InjectMocks private PlanSuiviServiceImpl service;

    private PlanSuiviRequest demande(LocalDate debut, LocalDate fin) {
        return new PlanSuiviRequest("patient-ahmed", "medecin-karim", "pharmacie-centrale", "8 rue Ibn Khaldoun, Ariana",
                TypeSoin.GLYCEMIE, Frequence.QUOTIDIENNE, debut, fin, LocalTime.of(10, 0), "glycemie>1.8");
    }

    @Test
    void creer_genereLesVisitesEtPrevientLePatient() {
        LocalDate demain = LocalDate.now().plusDays(1);
        when(planRepo.save(any(PlanSuivi.class))).thenAnswer(inv -> {
            PlanSuivi p = inv.getArgument(0);
            p.setId(3L);
            return p;
        });

        service.creer(demande(demain, demain.plusDays(2)));

        ArgumentCaptor<PlanSuiviCreeEvent> evenement = ArgumentCaptor.forClass(PlanSuiviCreeEvent.class);
        verify(publisher).publierPlanSuiviCree(evenement.capture());
        PlanSuiviCreeEvent e = evenement.getValue();
        assertThat(e.planId()).isEqualTo(3L);
        assertThat(e.patientId()).isEqualTo("patient-ahmed");
        assertThat(e.pharmacieId()).isEqualTo("pharmacie-centrale");
        assertThat(e.typeSoin()).isEqualTo("GLYCEMIE");
        assertThat(e.nombreVisites()).isEqualTo(3);
    }

    @Test
    void creer_dateFinAvantDebut_rienNEstPublie() {
        LocalDate demain = LocalDate.now().plusDays(1);

        assertThatThrownBy(() -> service.creer(demande(demain, demain.minusDays(1))))
                .isInstanceOf(RegleMetierException.class);
        verify(publisher, never()).publierPlanSuiviCree(any());
    }
}
