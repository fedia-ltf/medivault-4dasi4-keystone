package tn.esprit.medivault.dossier.messaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.medivault.dossier.messaging.events.OrdonnanceCreee;
import tn.esprit.medivault.dossier.messaging.events.OrdonnanceStatutModifie;
import tn.esprit.medivault.dossier.services.DossierService;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class DossierEventListenerOrdonnanceTest {

    @Mock private DossierService dossierService;
    @InjectMocks private DossierEventListener listener;

    @Test
    void ordonnanceCreee_pasEncoreAjouteeAuDossier() {
        listener.onOrdonnanceCreee(new OrdonnanceCreee("2", "ORD-2026-0002", "patient-ahmed", "medecin-karim",
                LocalDate.now()));

        // Elle n'entre dans le dossier qu'après la validation par la pharmacie
        verifyNoInteractions(dossierService);
    }

    @Test
    void valideeParLaPharmacie_ajouteeAuDossier() {
        listener.onOrdonnanceStatutModifie(new OrdonnanceStatutModifie("2", "ORD-2026-0002", "patient-ahmed",
                "medecin-karim", "VALIDEE", LocalDateTime.now()));

        verify(dossierService).enregistrerOrdonnance(eq("patient-ahmed"), eq(2L), eq("ORD-2026-0002"), any(),
                eq("medecin-karim"), eq("VALIDEE"), eq(true));
    }

    @Test
    void statutModifieParLaPharmacie_enregistreDansLeDossier() {
        listener.onOrdonnanceStatutModifie(new OrdonnanceStatutModifie("2", "ORD-2026-0002", "patient-ahmed",
                "medecin-karim", "DELIVREE", LocalDateTime.now()));

        verify(dossierService).enregistrerOrdonnance(eq("patient-ahmed"), eq(2L), eq("ORD-2026-0002"), any(),
                eq("medecin-karim"), eq("DELIVREE"), eq(true));
    }

    @Test
    void annuleeParLeMedecin_statutAnnuleeDansLeDossier() {
        listener.onOrdonnanceAnnulee(new tn.esprit.medivault.dossier.messaging.events.OrdonnanceAnnulee("2",
                "ORD-2026-0002", "patient-ahmed", "medecin-karim", "Erreur de posologie", LocalDateTime.now()));

        verify(dossierService).enregistrerOrdonnance(eq("patient-ahmed"), eq(2L), eq("ORD-2026-0002"), any(),
                eq("medecin-karim"), eq("ANNULEE"), eq(true));
    }

    @Test
    void statutSansPatient_ignore() {
        listener.onOrdonnanceStatutModifie(new OrdonnanceStatutModifie("2", "ORD-2026-0002", null,
                "medecin-karim", "DELIVREE", null));

        verifyNoInteractions(dossierService);
    }
}
