package tn.esprit.medivault.dossier.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.medivault.dossier.clients.RendezvousClient;
import tn.esprit.medivault.dossier.clients.UserClient;
import tn.esprit.medivault.dossier.dto.ConsultationRequest;
import tn.esprit.medivault.dossier.dto.ConsultationUpdateRequest;
import tn.esprit.medivault.dossier.dto.RendezVousResponse;
import tn.esprit.medivault.dossier.dto.UtilisateurResponse;
import tn.esprit.medivault.dossier.entities.Consultation;
import tn.esprit.medivault.dossier.entities.Dossier;
import tn.esprit.medivault.dossier.entities.StatutAcces;
import tn.esprit.medivault.dossier.exceptions.AccesRefuseException;
import tn.esprit.medivault.dossier.exceptions.ServiceIndisponibleException;
import tn.esprit.medivault.dossier.messaging.DossierEventPublisher;
import tn.esprit.medivault.dossier.repositories.AccesDossierRepository;
import tn.esprit.medivault.dossier.repositories.ConsultationRepository;
import tn.esprit.medivault.dossier.repositories.DossierRepository;
import tn.esprit.medivault.dossier.repositories.LienDossierRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Vérification du médecin auprès de user-service (client Feign simulé) avant toute écriture
 * sur les consultations : ajout, modification, suppression.
 */
@ExtendWith(MockitoExtension.class)
class DossierServiceTest {

    private static final String MEDECIN = "medecin-karim";
    private static final Long DOSSIER_ID = 1L;

    @Mock private DossierRepository dossierRepository;
    @Mock private ConsultationRepository consultationRepository;
    @Mock private AccesDossierRepository accesDossierRepository;
    @Mock private LienDossierRepository lienDossierRepository;
    @Mock private DossierMapper dossierMapper;
    @Mock private DossierEventPublisher eventPublisher;
    @Mock private UserClient userClient;
    @Mock private RendezvousClient rendezvousClient;

    @InjectMocks private DossierService service;

    private Dossier dossier;
    private ConsultationRequest requete;

    @BeforeEach
    void preparer() {
        dossier = new Dossier("patient-ahmed");
        dossier.setId(DOSSIER_ID);
        requete = new ConsultationRequest(MEDECIN, "Suivi", "RAS", "Tension normale", List.of("NFS"));
    }

    private static UtilisateurResponse compte(String role, boolean actif) {
        return new UtilisateurResponse(MEDECIN, "Trabelsi", "Karim", role, actif);
    }

    // ---- ajout ----

    @Test
    void ajout_medecinValide_consultationEnregistree() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("MEDECIN", true));
        when(dossierRepository.findById(DOSSIER_ID)).thenReturn(Optional.of(dossier));
        when(accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(DOSSIER_ID, MEDECIN, StatutAcces.ACTIF))
                .thenReturn(true);
        when(rendezvousClient.rendezVousConfirme("patient-ahmed", MEDECIN))
                .thenReturn(new RendezVousResponse(42L, "patient-ahmed", MEDECIN, "CONFIRME", LocalDateTime.now()));
        when(consultationRepository.save(any(Consultation.class))).thenAnswer(inv -> inv.getArgument(0));

        service.ajouterConsultation(DOSSIER_ID, requete);

        // La consultation est associée au rendez-vous confirmé renvoyé par rendezvous-service
        verify(consultationRepository).save(argThat((Consultation c) -> Long.valueOf(42L).equals(c.getRendezVousId())));
        verify(eventPublisher).publierConsultationAjoutee(any());
    }

    @Test
    void ajout_sansRendezVousConfirme_refuse403_rienEnregistre() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("MEDECIN", true));
        when(dossierRepository.findById(DOSSIER_ID)).thenReturn(Optional.of(dossier));
        when(accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(DOSSIER_ID, MEDECIN, StatutAcces.ACTIF))
                .thenReturn(true);
        // Le fallback Feign transforme le 404 de rendezvous-service en AccesRefuseException
        when(rendezvousClient.rendezVousConfirme("patient-ahmed", MEDECIN))
                .thenThrow(new AccesRefuseException("Aucun rendez-vous confirmé entre le patient patient-ahmed"
                        + " et le médecin medecin-karim : consultation refusée"));

        assertThatThrownBy(() -> service.ajouterConsultation(DOSSIER_ID, requete))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessageContaining("Aucun rendez-vous confirmé");
        verifyNoInteractions(consultationRepository, eventPublisher);
    }

    @Test
    void ajout_rendezvousServiceIndisponible_refuse503() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("MEDECIN", true));
        when(dossierRepository.findById(DOSSIER_ID)).thenReturn(Optional.of(dossier));
        when(accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(DOSSIER_ID, MEDECIN, StatutAcces.ACTIF))
                .thenReturn(true);
        when(rendezvousClient.rendezVousConfirme("patient-ahmed", MEDECIN))
                .thenThrow(new ServiceIndisponibleException("rendezvous-service indisponible"));

        assertThatThrownBy(() -> service.ajouterConsultation(DOSSIER_ID, requete))
                .isInstanceOf(ServiceIndisponibleException.class);
        verifyNoInteractions(consultationRepository, eventPublisher);
    }

    @Test
    void ajout_medecinInactif_refuse403_sansAutreTraitement() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("MEDECIN", false));

        assertThatThrownBy(() -> service.ajouterConsultation(DOSSIER_ID, requete))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessageContaining("désactivé");
        verifyNoInteractions(dossierRepository, consultationRepository, accesDossierRepository, eventPublisher);
    }

    @Test
    void ajout_medecinIntrouvable_refuse403() {
        // Le fallback Feign transforme le 404 de user-service en AccesRefuseException
        when(userClient.trouverUtilisateur(MEDECIN))
                .thenThrow(new AccesRefuseException("Le compte medecin-karim n'existe pas dans user-service"));

        assertThatThrownBy(() -> service.ajouterConsultation(DOSSIER_ID, requete))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessageContaining("n'existe pas");
        verifyNoInteractions(consultationRepository);
    }

    @Test
    void ajout_compteQuiNestPasMedecin_refuse403() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("PHARMACIEN", true));

        assertThatThrownBy(() -> service.ajouterConsultation(DOSSIER_ID, requete))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessageContaining("n'est pas un médecin");
        verifyNoInteractions(consultationRepository);
    }

    @Test
    void ajout_userServiceIndisponible_refuse503() {
        when(userClient.trouverUtilisateur(MEDECIN))
                .thenThrow(new ServiceIndisponibleException("user-service indisponible"));

        assertThatThrownBy(() -> service.ajouterConsultation(DOSSIER_ID, requete))
                .isInstanceOf(ServiceIndisponibleException.class);
        verifyNoInteractions(dossierRepository, consultationRepository);
    }

    // ---- modification et suppression ----

    @Test
    void modification_medecinInactif_refuse403() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("MEDECIN", false));
        ConsultationUpdateRequest maj = new ConsultationUpdateRequest(MEDECIN, "Suivi", "RAS", "");

        assertThatThrownBy(() -> service.modifierConsultation(DOSSIER_ID, 5L, maj))
                .isInstanceOf(AccesRefuseException.class);
        verifyNoInteractions(consultationRepository);
    }

    @Test
    void suppression_userServiceIndisponible_refuse503() {
        when(userClient.trouverUtilisateur(MEDECIN))
                .thenThrow(new ServiceIndisponibleException("user-service indisponible"));

        assertThatThrownBy(() -> service.supprimerConsultation(DOSSIER_ID, 5L, MEDECIN))
                .isInstanceOf(ServiceIndisponibleException.class);
        verify(dossierRepository, never()).save(any());
    }

    @Test
    void suppression_medecinValide_regleAuteurToujoursAppliquee() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("MEDECIN", true));
        when(dossierRepository.findById(DOSSIER_ID)).thenReturn(Optional.of(dossier));
        Consultation autreAuteur = Consultation.builder().id(5L).medecinId("medecin-autre").dossier(dossier).build();
        when(consultationRepository.findByIdAndDossierId(5L, DOSSIER_ID)).thenReturn(Optional.of(autreAuteur));
        when(accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(DOSSIER_ID, MEDECIN, StatutAcces.ACTIF))
                .thenReturn(true);

        assertThatThrownBy(() -> service.supprimerConsultation(DOSSIER_ID, 5L, MEDECIN))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessageContaining("Seul le médecin auteur");
        verify(dossierRepository, never()).save(any());
    }

    // ---- informations médicales (allergies lues par ordonnance-service) ----

    @Test
    void infos_medecinAvecAcces_allergiesNettoyeesEtEnregistrees() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("MEDECIN", true));
        when(dossierRepository.findById(DOSSIER_ID)).thenReturn(Optional.of(dossier));
        when(accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(DOSSIER_ID, MEDECIN, StatutAcces.ACTIF))
                .thenReturn(true);
        when(dossierRepository.save(any(Dossier.class))).thenAnswer(i -> i.getArgument(0));

        service.modifierInformationsMedicales(DOSSIER_ID, new tn.esprit.medivault.dossier.dto.InformationsMedicalesRequest(
                MEDECIN, tn.esprit.medivault.dossier.entities.GroupeSanguin.O_POSITIF,
                List.of(" Pénicilline ", "pénicilline", "", "Buprénorphine"), "Diabète de type 2"));

        org.assertj.core.api.Assertions.assertThat(dossier.getAllergies()).containsExactly("Pénicilline", "Buprénorphine");
        org.assertj.core.api.Assertions.assertThat(dossier.getGroupeSanguin())
                .isEqualTo(tn.esprit.medivault.dossier.entities.GroupeSanguin.O_POSITIF);
        org.assertj.core.api.Assertions.assertThat(dossier.getAntecedents()).isEqualTo("Diabète de type 2");
    }

    @Test
    void infos_medecinSansAccesActif_refuse() {
        when(userClient.trouverUtilisateur(MEDECIN)).thenReturn(compte("MEDECIN", true));
        when(dossierRepository.findById(DOSSIER_ID)).thenReturn(Optional.of(dossier));
        when(accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(DOSSIER_ID, MEDECIN, StatutAcces.ACTIF))
                .thenReturn(false);

        assertThatThrownBy(() -> service.modifierInformationsMedicales(DOSSIER_ID,
                new tn.esprit.medivault.dossier.dto.InformationsMedicalesRequest(MEDECIN, null, List.of("pénicilline"), null)))
                .isInstanceOf(AccesRefuseException.class);
        verify(dossierRepository, never()).save(any());
    }
}
