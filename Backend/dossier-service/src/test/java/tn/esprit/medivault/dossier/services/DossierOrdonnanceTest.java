package tn.esprit.medivault.dossier.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.medivault.dossier.clients.UserClient;
import tn.esprit.medivault.dossier.dto.PatientMedecinResponse;
import tn.esprit.medivault.dossier.entities.AccesDossier;
import tn.esprit.medivault.dossier.entities.Dossier;
import tn.esprit.medivault.dossier.entities.StatutAcces;
import tn.esprit.medivault.dossier.entities.LienDossier;
import tn.esprit.medivault.dossier.entities.TypeLien;
import tn.esprit.medivault.dossier.messaging.DossierEventPublisher;
import tn.esprit.medivault.dossier.repositories.AccesDossierRepository;
import tn.esprit.medivault.dossier.repositories.ConsultationRepository;
import tn.esprit.medivault.dossier.repositories.DossierRepository;
import tn.esprit.medivault.dossier.repositories.LienDossierRepository;

import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Ordonnances dans le dossier (création, validation par la pharmacie) et patients d'un médecin. */
@ExtendWith(MockitoExtension.class)
class DossierOrdonnanceTest {

    @Mock private DossierRepository dossierRepository;
    @Mock private ConsultationRepository consultationRepository;
    @Mock private AccesDossierRepository accesDossierRepository;
    @Mock private LienDossierRepository lienDossierRepository;
    @Mock private DossierMapper dossierMapper;
    @Mock private DossierEventPublisher eventPublisher;
    @Mock private UserClient userClient;

    @InjectMocks private DossierService service;

    private Dossier dossier;

    @BeforeEach
    void dossierExistant() {
        dossier = new Dossier("patient-ahmed");
        dossier.setId(1L);
    }

    private void lienExistant(LienDossier lien) {
        when(dossierRepository.findByPatientId("patient-ahmed")).thenReturn(Optional.of(dossier));
        when(lienDossierRepository.findByDossierIdAndTypeAndReferenceId(1L, TypeLien.ORDONNANCE, "ORD-2026-0002"))
                .thenReturn(Optional.ofNullable(lien));
        when(lienDossierRepository.save(any(LienDossier.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void validationParLaPharmacie_ordonnanceAbsente_ajouteeAuDossier() {
        lienExistant(null);

        LienDossier lien = service.enregistrerOrdonnance("patient-ahmed", 2L, "ORD-2026-0002",
                LocalDateTime.now(), "medecin-karim", "VALIDEE", true);

        assertThat(lien.getType()).isEqualTo(TypeLien.ORDONNANCE);
        assertThat(lien.getOrdonnanceId()).isEqualTo(2L);
        assertThat(lien.getStatut()).isEqualTo("VALIDEE");
        assertThat(lien.getLibelle()).isEqualTo("Ordonnance ORD-2026-0002");
        assertThat(lien.getDossier()).isSameAs(dossier);
    }

    @Test
    void changementDeStatut_metAJourLeLienExistant() {
        LienDossier existant = LienDossier.builder().id(5L).type(TypeLien.ORDONNANCE).referenceId("ORD-2026-0002")
                .statut("VALIDEE").dossier(dossier).build();
        lienExistant(existant);

        LienDossier lien = service.enregistrerOrdonnance("patient-ahmed", 2L, "ORD-2026-0002",
                LocalDateTime.now(), "medecin-karim", "DELIVREE", true);

        assertThat(lien).isSameAs(existant);
        assertThat(lien.getStatut()).isEqualTo("DELIVREE");
        assertThat(lien.getOrdonnanceId()).isEqualTo(2L);
    }

    @Test
    void creationRecueApresLaValidation_nEcrasePasLeStatut() {
        LienDossier existant = LienDossier.builder().id(5L).type(TypeLien.ORDONNANCE).referenceId("ORD-2026-0002")
                .statut("DELIVREE").dossier(dossier).build();
        lienExistant(existant);

        LienDossier lien = service.enregistrerOrdonnance("patient-ahmed", 2L, "ORD-2026-0002",
                LocalDateTime.now(), "medecin-karim", "VALIDEE", false);

        assertThat(lien.getStatut()).isEqualTo("DELIVREE");
    }

    @Test
    void tousLesPatients_unParDossier() {
        Dossier autre = new Dossier("patient-sarra");
        autre.setId(2L);
        when(dossierRepository.findAll(any(Sort.class))).thenReturn(List.of(dossier, autre));

        assertThat(service.tousLesPatients()).extracting("patientId").containsExactly("patient-ahmed", "patient-sarra");
    }

    @Test
    void patientsDuMedecin_listeDesConsultations() {
        List<PatientMedecinResponse> patients = List.of(
                new PatientMedecinResponse("patient-ahmed", 1L, 3L, LocalDateTime.now()));
        when(consultationRepository.findPatientsDuMedecin("medecin-karim")).thenReturn(patients);

        assertThat(service.patientsDuMedecin("medecin-karim")).isEqualTo(patients);
    }

    @Test
    void patientsDuMedecin_ajouteLesPatientsAvecAccesActifSansConsultation() {
        Dossier sarra = new Dossier("patient-sarra");
        sarra.setId(2L);
        when(consultationRepository.findPatientsDuMedecin("medecin-karim"))
                .thenReturn(List.of(new PatientMedecinResponse("patient-ahmed", 1L, 3L, LocalDateTime.now())));
        when(accesDossierRepository.findByProfessionnelIdAndStatut("medecin-karim", StatutAcces.ACTIF)).thenReturn(List.of(
                AccesDossier.builder().professionnelId("medecin-karim").statut(StatutAcces.ACTIF).dossier(dossier).build(),
                AccesDossier.builder().professionnelId("medecin-karim").statut(StatutAcces.ACTIF).dossier(sarra).build()));

        List<PatientMedecinResponse> patients = service.patientsDuMedecin("medecin-karim");

        assertThat(patients).extracting("patientId").containsExactly("patient-ahmed", "patient-sarra");
        assertThat(patients.get(1).nombreConsultations()).isZero();
    }
}
