package tn.esprit.medivault.soindomicile.messaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.medivault.soindomicile.dto.MedicamentRetireEvent;
import tn.esprit.medivault.soindomicile.services.IVisiteService;

import java.time.LocalDateTime;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Consommation de MedicamentRetire : RG8, les injections prévues de ce médicament sont annulées. */
@ExtendWith(MockitoExtension.class)
class MedicamentRetireListenerTest {

    @Mock private IVisiteService visiteService;
    @InjectMocks private MedicamentRetireListener listener;

    @Test
    void medicamentRetire_annuleLesInjections() {
        listener.onMedicamentRetire(new MedicamentRetireEvent(7L, "Insuline", "Lot rappelé", LocalDateTime.now()));

        verify(visiteService).annulerInjections(7L, "Lot rappelé");
    }

    @Test
    void motifAbsent_motifParDefaut() {
        listener.onMedicamentRetire(new MedicamentRetireEvent(7L, null, " ", null));

        verify(visiteService).annulerInjections(7L, "retrait du médicament");
    }

    @Test
    void idAbsent_messageIgnore() {
        listener.onMedicamentRetire(new MedicamentRetireEvent(null, "Insuline", "Lot rappelé", null));

        verifyNoInteractions(visiteService);
    }
}
