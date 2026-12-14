package tn.esprit.medivault.soindomicile.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tn.esprit.medivault.soindomicile.clients.OrdonnanceClient;
import tn.esprit.medivault.soindomicile.dto.OrdonnanceDTO;
import tn.esprit.medivault.soindomicile.entities.TypeSoin;
import tn.esprit.medivault.soindomicile.exceptions.OrdonnanceInvalideException;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** RG2 : appel synchrone à ordonnance-service avant une injection ou une prise de sang. */
@ExtendWith(MockitoExtension.class)
class VerificationOrdonnanceTest {

    private static final String PATIENT = "patient-ahmed";

    @Mock private OrdonnanceClient ordonnanceClient;
    @InjectMocks private VerificationOrdonnance verification;

    @BeforeEach
    void statutsAcceptes() {
        ReflectionTestUtils.setField(verification, "statutsAcceptes", List.of("VALIDEE", "PARTIELLEMENT_DELIVREE"));
    }

    private static OrdonnanceDTO ordonnance(String patient, String statut, LocalDate expiration) {
        return new OrdonnanceDTO(1L, "ORD-2026-0001", patient, statut, expiration);
    }

    @Test
    void mesureDeTension_pasDOrdonnance_pasDAppel() {
        assertThatCode(() -> verification.verifier(TypeSoin.MESURE_TENSION, null, PATIENT)).doesNotThrowAnyException();
        verifyNoInteractions(ordonnanceClient);
    }

    @Test
    void injectionSansOrdonnance_refusee() {
        assertThatThrownBy(() -> verification.verifier(TypeSoin.INJECTION, null, PATIENT))
                .isInstanceOf(OrdonnanceInvalideException.class);
        verifyNoInteractions(ordonnanceClient);
    }

    @Test
    void ordonnanceValideDuPatient_acceptee() {
        when(ordonnanceClient.getById(1L)).thenReturn(ordonnance(PATIENT, "VALIDEE", LocalDate.now().plusDays(10)));

        assertThatCode(() -> verification.verifier(TypeSoin.INJECTION, 1L, PATIENT)).doesNotThrowAnyException();
    }

    @Test
    void ordonnanceDUnAutrePatient_refusee() {
        when(ordonnanceClient.getById(1L)).thenReturn(ordonnance("patient-autre", "VALIDEE", null));

        assertThatThrownBy(() -> verification.verifier(TypeSoin.INJECTION, 1L, PATIENT))
                .isInstanceOf(OrdonnanceInvalideException.class)
                .hasMessageContaining("n'appartient pas");
    }

    @Test
    void ordonnanceNonValidee_refusee() {
        when(ordonnanceClient.getById(1L)).thenReturn(ordonnance(PATIENT, "EN_ATTENTE_VERIFICATION", null));

        assertThatThrownBy(() -> verification.verifier(TypeSoin.PRISE_DE_SANG, 1L, PATIENT))
                .isInstanceOf(OrdonnanceInvalideException.class)
                .hasMessageContaining("non valide");
    }

    @Test
    void ordonnanceExpiree_refusee() {
        when(ordonnanceClient.getById(1L)).thenReturn(ordonnance(PATIENT, "VALIDEE", LocalDate.now().minusDays(1)));

        assertThatThrownBy(() -> verification.verifier(TypeSoin.INJECTION, 1L, PATIENT))
                .isInstanceOf(OrdonnanceInvalideException.class)
                .hasMessageContaining("expirée");
    }
}
