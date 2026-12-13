package tn.esprit.medivault.soindomicile.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.medivault.soindomicile.clients.MedicamentClient;
import tn.esprit.medivault.soindomicile.clients.OrdonnanceClient;
import tn.esprit.medivault.soindomicile.dto.*;
import tn.esprit.medivault.soindomicile.entities.*;
import tn.esprit.medivault.soindomicile.exceptions.AccesRefuseException;
import tn.esprit.medivault.soindomicile.exceptions.RegleMetierException;
import tn.esprit.medivault.soindomicile.messaging.SoinEventPublisher;
import tn.esprit.medivault.soindomicile.notifications.WhatsAppNotifier;
import tn.esprit.medivault.soindomicile.repositories.InfirmierRepository;
import tn.esprit.medivault.soindomicile.repositories.VisiteRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Règles métier de VisiteServiceImpl (RG2 à RG9), avec les dépendances simulées. */
@ExtendWith(MockitoExtension.class)
class VisiteServiceImplTest {

    private static final String PATIENT = "patient-ahmed";
    private static final String PHARMACIE = "ph-ennasr";
    private static final String PHARMACIEN = "pharmacie-centrale";

    @Mock private VisiteRepository repo;
    @Mock private VerificationOrdonnance verificationOrdonnance;
    @Mock private MedicamentClient medicamentClient;
    @Mock private OrdonnanceClient ordonnanceClient;
    @Mock private SoinEventPublisher publisher;
    @Mock private InfirmierRepository infirmierRepo;
    @Mock private WhatsAppNotifier whatsApp;

    @InjectMocks private VisiteServiceImpl service;

    private final LocalDateTime demain10h = LocalDate.now().plusDays(1).atTime(10, 0);

    private VisiteRequest demande(TypeSoin type, Long ordonnanceId, Long medicamentId, boolean sensible) {
        return new VisiteRequest(PATIENT, PHARMACIE, demain10h, "Ariana", null, null,
                type, ordonnanceId, medicamentId, sensible, null);
    }

    private Visite visite(StatutVisite statut) {
        return Visite.builder().id(1L).patientId(PATIENT).pharmacieId(PHARMACIE)
                .date(demain10h).adresse("Ariana").typeSoin(TypeSoin.INJECTION)
                .ordonnanceId(1L).medicamentId(7L).statut(statut).build();
    }

    private static Infirmier infirmier(String pharmacie, LocalTime debut, LocalTime fin) {
        return Infirmier.builder().id(3L).prenom("Sonia").nom("Ben Ali").telephone("+216 20 000 000")
                .pharmacieId(pharmacie).heureDebut(debut).heureFin(fin).build();
    }

    // ---------- Demande ----------

    @Test
    void demander_soinValide_enregistreAuStatutDemandee() {
        when(repo.save(any(Visite.class))).thenAnswer(i -> i.getArgument(0));

        Visite v = service.demander(demande(TypeSoin.MESURE_TENSION, null, null, false));

        assertThat(v.getStatut()).isEqualTo(StatutVisite.DEMANDEE);
        verify(verificationOrdonnance).verifier(TypeSoin.MESURE_TENSION, null, PATIENT);
        ArgumentCaptor<VisiteDemandeeEvent> demande = ArgumentCaptor.forClass(VisiteDemandeeEvent.class);
        verify(publisher).publierVisiteDemandee(demande.capture());          // le pharmacien est prévenu
        assertThat(demande.getValue().pharmacieId()).isEqualTo(PHARMACIE);
        assertThat(demande.getValue().typeSoin()).isEqualTo("MESURE_TENSION");
    }

    @Test
    void demander_patientDejaUneVisiteACetteHeure_RG3() {
        when(repo.existsByPatientIdAndDateAndStatutIn(eq(PATIENT), eq(demain10h), anyCollection())).thenReturn(true);

        assertThatThrownBy(() -> service.demander(demande(TypeSoin.GLYCEMIE, null, null, false)))
                .isInstanceOf(RegleMetierException.class);
        verify(repo, never()).save(any(Visite.class));
        verifyNoInteractions(verificationOrdonnance);
        verifyNoInteractions(publisher);
    }

    // ---------- Modification, suppression, annulation ----------

    @Test
    void modifier_visiteAcceptee_refuse() {
        when(repo.findById(1L)).thenReturn(Optional.of(visite(StatutVisite.ACCEPTEE)));

        assertThatThrownBy(() -> service.modifier(1L, new VisiteUpdateRequest(demain10h, "Tunis")))
                .isInstanceOf(RegleMetierException.class);
    }

    @Test
    void supprimer_visiteAcceptee_refuse() {
        when(repo.findById(1L)).thenReturn(Optional.of(visite(StatutVisite.ACCEPTEE)));

        assertThatThrownBy(() -> service.supprimer(1L)).isInstanceOf(RegleMetierException.class);
        verify(repo, never()).delete(any(Visite.class));
    }

    @Test
    void annuler_moinsDe2hAvant_RG5() {
        Visite v = visite(StatutVisite.DEMANDEE);
        v.setDate(LocalDateTime.now().plusMinutes(30));
        when(repo.findById(1L)).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> service.annuler(1L)).isInstanceOf(RegleMetierException.class);
    }

    @Test
    void annuler_plusDe2hAvant_statutAnnulee() {
        when(repo.findById(1L)).thenReturn(Optional.of(visite(StatutVisite.DEMANDEE)));
        when(repo.save(any(Visite.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.annuler(1L).getStatut()).isEqualTo(StatutVisite.ANNULEE);
    }

    // ---------- Acceptation (RG9 + vente synchrone) ----------

    @Test
    void accepter_infirmierHorsHoraires_RG9() {
        when(repo.findById(1L)).thenReturn(Optional.of(visite(StatutVisite.DEMANDEE)));
        when(infirmierRepo.findById(3L)).thenReturn(Optional.of(infirmier(PHARMACIE, LocalTime.of(14, 0), LocalTime.of(18, 0))));

        assertThatThrownBy(() -> service.accepter(1L, new AcceptationRequest(PHARMACIEN, 3L)))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("disponible");
        verifyNoInteractions(medicamentClient);
    }

    @Test
    void accepter_infirmierDUneAutrePharmacie_refuse() {
        when(repo.findById(1L)).thenReturn(Optional.of(visite(StatutVisite.DEMANDEE)));
        when(infirmierRepo.findById(3L)).thenReturn(Optional.of(infirmier("ph-lac", LocalTime.of(8, 0), LocalTime.of(18, 0))));

        assertThatThrownBy(() -> service.accepter(1L, new AcceptationRequest(PHARMACIEN, 3L)))
                .isInstanceOf(RegleMetierException.class);
    }

    @Test
    void accepter_medicamentSensible_enregistreLaVenteEtAffecteLInfirmier() {
        Visite v = visite(StatutVisite.DEMANDEE);
        v.setMedicamentSensible(true);
        when(repo.findById(1L)).thenReturn(Optional.of(v));
        when(infirmierRepo.findById(3L)).thenReturn(Optional.of(infirmier(PHARMACIE, LocalTime.of(8, 0), LocalTime.of(18, 0))));
        when(ordonnanceClient.getById(1L)).thenReturn(new OrdonnanceDTO(1L, "ORD-2026-0001", PATIENT, "VALIDEE", null));
        when(repo.save(any(Visite.class))).thenAnswer(i -> i.getArgument(0));

        Visite acceptee = service.accepter(1L, new AcceptationRequest(PHARMACIEN, 3L));

        verify(medicamentClient).enregistrerVente(new VenteRequest(PHARMACIE, "ORD-2026-0001", 7L, 1));
        assertThat(acceptee.getStatut()).isEqualTo(StatutVisite.ACCEPTEE);
        assertThat(acceptee.getInfirmierNom()).isEqualTo("Sonia Ben Ali");
        assertThat(acceptee.getPharmacienId()).isEqualTo(PHARMACIEN);
        verify(whatsApp).envoyer(acceptee);
        // le patient est prévenu dans son espace
        ArgumentCaptor<InfirmierAffecteEvent> affectation = ArgumentCaptor.forClass(InfirmierAffecteEvent.class);
        verify(publisher).publierInfirmierAffecte(affectation.capture());
        assertThat(affectation.getValue().patientId()).isEqualTo(PATIENT);
        assertThat(affectation.getValue().infirmierNom()).isEqualTo("Sonia Ben Ali");
    }

    // ---------- Rapport (RG6, RG4, RG7) ----------

    @Test
    void rapport_publieSoinRealise_RG6() {
        Visite v = visite(StatutVisite.ACCEPTEE);
        v.setPharmacienId(PHARMACIEN);
        v.setInfirmierNom("Sonia Ben Ali");
        when(repo.findById(1L)).thenReturn(Optional.of(v));
        when(repo.save(any(Visite.class))).thenAnswer(i -> i.getArgument(0));

        Visite realisee = service.saisirRapport(1L, new RapportRequest(PHARMACIEN, null, null, true, "10 UI", "RAS"));

        assertThat(realisee.getStatut()).isEqualTo(StatutVisite.REALISEE);
        ArgumentCaptor<SoinRealiseEvent> evenement = ArgumentCaptor.forClass(SoinRealiseEvent.class);
        verify(publisher).publierSoinRealise(evenement.capture());
        assertThat(evenement.getValue().patientId()).isEqualTo(PATIENT);
        assertThat(evenement.getValue().typeSoin()).isEqualTo("INJECTION");
        verify(publisher, never()).publierAlerteMesure(any());
    }

    @Test
    void rapport_mesureAuDessusDuSeuil_publieAlerte_RG4() {
        PlanSuivi plan = PlanSuivi.builder().id(9L).medecinId("medecin-karim").seuilAlerte("tension>14/9").build();
        Visite v = visite(StatutVisite.ACCEPTEE);
        v.setTypeSoin(TypeSoin.MESURE_TENSION);
        v.setPharmacienId(PHARMACIEN);
        v.setPlan(plan);
        when(repo.findById(1L)).thenReturn(Optional.of(v));
        when(repo.save(any(Visite.class))).thenAnswer(i -> i.getArgument(0));

        service.saisirRapport(1L, new RapportRequest(PHARMACIEN, "16/10", null, false, null, null));

        verify(publisher).publierSoinRealise(any());
        verify(publisher).publierAlerteMesure(any(AlerteMesureEvent.class));
    }

    @Test
    void rapport_mesureDeTensionSansTension_refuse_RG10() {
        Visite v = visite(StatutVisite.ACCEPTEE);
        v.setTypeSoin(TypeSoin.MESURE_TENSION);
        v.setPharmacienId(PHARMACIEN);
        when(repo.findById(1L)).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> service.saisirRapport(1L, new RapportRequest(PHARMACIEN, null, 1.2, false, null, null)))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("tension");
        verifyNoInteractions(publisher);
    }

    @Test
    void rapport_injectionNonFaiteSansExplication_refuse_RG10() {
        Visite v = visite(StatutVisite.ACCEPTEE);
        v.setPharmacienId(PHARMACIEN);
        when(repo.findById(1L)).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> service.saisirRapport(1L, new RapportRequest(PHARMACIEN, null, null, false, null, " ")))
                .isInstanceOf(RegleMetierException.class);
    }

    @Test
    void rapport_glycemie_neGardeQueLaGlycemie_RG10() {
        Visite v = visite(StatutVisite.ACCEPTEE);
        v.setTypeSoin(TypeSoin.GLYCEMIE);
        v.setPharmacienId(PHARMACIEN);
        when(repo.findById(1L)).thenReturn(Optional.of(v));
        when(repo.save(any(Visite.class))).thenAnswer(i -> i.getArgument(0));

        Visite realisee = service.saisirRapport(1L, new RapportRequest(PHARMACIEN, "13/8", 1.05, true, null, "À jeun"));

        assertThat(realisee.getGlycemie()).isEqualTo(1.05);
        assertThat(realisee.getTension()).isNull();
        assertThat(realisee.isInjectionFaite()).isFalse();
    }

    @Test
    void rapport_parUnAutrePharmacien_refuse403() {
        Visite v = visite(StatutVisite.ACCEPTEE);
        v.setPharmacienId(PHARMACIEN);
        when(repo.findById(1L)).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> service.saisirRapport(1L, new RapportRequest("autre", null, null, true, null, null)))
                .isInstanceOf(AccesRefuseException.class);
        verifyNoInteractions(publisher);
    }

    @Test
    void rapport_visiteNonAcceptee_RG7() {
        when(repo.findById(1L)).thenReturn(Optional.of(visite(StatutVisite.DEMANDEE)));

        assertThatThrownBy(() -> service.saisirRapport(1L, new RapportRequest(PHARMACIEN, null, null, true, null, null)))
                .isInstanceOf(RegleMetierException.class);
        verifyNoInteractions(publisher);
    }

    // ---------- RG8 : médicament retiré ----------

    @Test
    void annulerInjections_annuleLesInjectionsPrevues_RG8() {
        Visite a = visite(StatutVisite.DEMANDEE);
        Visite b = visite(StatutVisite.ACCEPTEE);
        when(repo.findByMedicamentIdAndTypeSoinAndStatutIn(eq(7L), eq(TypeSoin.INJECTION), anyCollection()))
                .thenReturn(List.of(a, b));

        int nombre = service.annulerInjections(7L, "retrait du marché");

        assertThat(nombre).isEqualTo(2);
        assertThat(a.getStatut()).isEqualTo(StatutVisite.ANNULEE);
        assertThat(b.getStatut()).isEqualTo(StatutVisite.ANNULEE);
        assertThat(a.getObservations()).contains("retrait du marché");
        verify(repo).saveAll(List.of(a, b));
    }
}
