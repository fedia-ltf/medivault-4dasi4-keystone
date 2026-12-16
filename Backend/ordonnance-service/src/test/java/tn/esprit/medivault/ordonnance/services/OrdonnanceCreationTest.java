package tn.esprit.medivault.ordonnance.services;

import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import tn.esprit.medivault.ordonnance.clients.DossierClient;
import tn.esprit.medivault.ordonnance.clients.DossierClientFallbackFactory;
import tn.esprit.medivault.ordonnance.dto.AllergieResponseDTO;
import tn.esprit.medivault.ordonnance.dto.LigneOrdonnanceDTO;
import tn.esprit.medivault.ordonnance.dto.OrdonnanceRequestDTO;
import tn.esprit.medivault.ordonnance.entity.Ordonnance;
import tn.esprit.medivault.ordonnance.entity.StatutOrdonnance;
import tn.esprit.medivault.ordonnance.exceptions.ConflitMedicamentException;
import tn.esprit.medivault.ordonnance.exceptions.ServiceIndisponibleException;
import tn.esprit.medivault.ordonnance.messaging.RabbitConfig;
import tn.esprit.medivault.ordonnance.repository.OrdonnanceRepository;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Création (contrôle des allergies, panne de dossier-service), repli 404 et expiration des ordonnances. */
@ExtendWith(MockitoExtension.class)
class OrdonnanceCreationTest {

    @Mock private OrdonnanceRepository repository;
    @Mock private DossierClient dossierClient;
    @Mock private RabbitTemplate rabbitTemplate;
    @Mock private ApplicationEventPublisher evenements;
    @Mock private tn.esprit.medivault.ordonnance.clients.RendezvousClient rendezvousClient;
    @InjectMocks private OrdonnanceService service;

    private static OrdonnanceRequestDTO demande(String nomMedicament) {
        return new OrdonnanceRequestDTO("patient-ahmed", "medecin-karim", null,
                List.of(new LigneOrdonnanceDTO(1L, nomMedicament, "1 injection/jour", 7, 3)));
    }

    @Test
    void creation_sansAllergie_valideeEtPubliee() {
        when(dossierClient.getAllergies("patient-ahmed")).thenReturn(new AllergieResponseDTO("patient-ahmed", List.of()));
        when(repository.save(any(Ordonnance.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.creer(demande("Subutex 8 mg (buprénorphine)")).getStatut()).isEqualTo("VALIDEE");
        verify(rabbitTemplate).convertAndSend(eq(RabbitConfig.EXCHANGE), eq("ordonnance.creee"), any(Object.class));
    }

    @Test
    void creation_allergieALaMolecule_refusee_memeSansAccents() {
        when(dossierClient.getAllergies("patient-ahmed"))
                .thenReturn(new AllergieResponseDTO("patient-ahmed", List.of("Buprenorphine")));

        assertThatThrownBy(() -> service.creer(demande("Subutex 8 mg (buprénorphine)")))
                .isInstanceOf(ConflitMedicamentException.class);
        verify(repository, never()).save(any(Ordonnance.class));
    }

    @Test
    void creation_dossierServiceEnPanne_enAttenteDeVerification() {
        when(dossierClient.getAllergies("patient-ahmed")).thenThrow(new ServiceIndisponibleException("arrêté"));
        when(repository.save(any(Ordonnance.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.creer(demande("Doliprane")).getStatut()).isEqualTo("EN_ATTENTE_VERIFICATION");
        verifyNoInteractions(rabbitTemplate);
    }

    // ---- appel synchrone rendezvous-service : rendez-vous associé à la consultation ----

    private static OrdonnanceRequestDTO demandeAvecConsultation(Long consultationId) {
        return new OrdonnanceRequestDTO("patient-ahmed", "medecin-karim", consultationId,
                List.of(new LigneOrdonnanceDTO(1L, "Doliprane", "1 cp/jour", 5, 1)));
    }

    @Test
    void creation_consultationAvecRendezVousDuPatientEtDuMedecin_validee() {
        when(rendezvousClient.getRendezVousParConsultation(12L))
                .thenReturn(new tn.esprit.medivault.ordonnance.dto.RendezVousDTO(3L, "patient-ahmed", "medecin-karim", "TERMINE", 12L));
        when(dossierClient.getAllergies("patient-ahmed")).thenReturn(new AllergieResponseDTO("patient-ahmed", List.of()));
        when(repository.save(any(Ordonnance.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.creer(demandeAvecConsultation(12L)).getStatut()).isEqualTo("VALIDEE");
    }

    @Test
    void creation_consultationSansRendezVous_refusee() {
        when(rendezvousClient.getRendezVousParConsultation(99L)).thenThrow(
                new tn.esprit.medivault.ordonnance.exceptions.RendezVousInvalideException("Aucun rendez-vous associé à la consultation 99"));

        assertThatThrownBy(() -> service.creer(demandeAvecConsultation(99L)))
                .isInstanceOf(tn.esprit.medivault.ordonnance.exceptions.RendezVousInvalideException.class);
        verify(repository, never()).save(any(Ordonnance.class));
        verifyNoInteractions(dossierClient, rabbitTemplate);
    }

    @Test
    void creation_rendezVousDUnAutreMedecin_refusee() {
        when(rendezvousClient.getRendezVousParConsultation(12L))
                .thenReturn(new tn.esprit.medivault.ordonnance.dto.RendezVousDTO(3L, "patient-ahmed", "medecin-autre", "TERMINE", 12L));

        assertThatThrownBy(() -> service.creer(demandeAvecConsultation(12L)))
                .isInstanceOf(tn.esprit.medivault.ordonnance.exceptions.RendezVousInvalideException.class)
                .hasMessageContaining("medecin-autre");
        verify(repository, never()).save(any(Ordonnance.class));
    }

    @Test
    void creation_rendezvousServiceEnPanne_enAttenteDeVerification() {
        when(rendezvousClient.getRendezVousParConsultation(12L)).thenThrow(new ServiceIndisponibleException("arrêté"));
        when(repository.save(any(Ordonnance.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.creer(demandeAvecConsultation(12L)).getStatut()).isEqualTo("EN_ATTENTE_VERIFICATION");
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void repli_rendezvous404_refus_injoignable_indisponible() {
        Request requete = Request.create(Request.HttpMethod.GET, "/x", Map.of(), null, StandardCharsets.UTF_8, null);
        FeignException introuvable = new FeignException.NotFound("404", requete, null, Map.of());
        var fabrique = new tn.esprit.medivault.ordonnance.clients.RendezvousClientFallbackFactory();

        assertThatThrownBy(() -> fabrique.create(introuvable).getRendezVousParConsultation(5L))
                .isInstanceOf(tn.esprit.medivault.ordonnance.exceptions.RendezVousInvalideException.class);
        assertThatThrownBy(() -> fabrique.create(new ConnectException("refus")).getRendezVousParConsultation(5L))
                .isInstanceOf(ServiceIndisponibleException.class);
    }

    // ---- annulation : événement asynchrone OrdonnanceAnnulee ----

    private Ordonnance ordonnance(StatutOrdonnance statut) {
        Ordonnance o = new Ordonnance();
        o.setId(7L);
        o.setCode("ORD-2026-0007");
        o.setPatientId("patient-ahmed");
        o.setMedecinId("medecin-karim");
        o.setStatut(statut);
        o.setDateEmission(LocalDate.now());
        o.setDateExpiration(LocalDate.now().plusMonths(3));
        when(repository.findById(7L)).thenReturn(java.util.Optional.of(o));
        return o;
    }

    @Test
    void annulation_parLeMedecinPrescripteur_annuleeEtPubliee() {
        ordonnance(StatutOrdonnance.VALIDEE);
        when(repository.save(any(Ordonnance.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.annuler(7L, "medecin-karim", "Erreur de posologie").getStatut()).isEqualTo("ANNULEE");
        verify(rabbitTemplate).convertAndSend(eq(RabbitConfig.EXCHANGE), eq(RabbitConfig.ROUTING_KEY_ANNULEE),
                argThat((Object e) -> e instanceof tn.esprit.medivault.ordonnance.messaging.OrdonnanceAnnuleeEvent ev
                        && "ORD-2026-0007".equals(ev.getCode()) && "Erreur de posologie".equals(ev.getMotif())));
    }

    @Test
    void annulation_ordonnanceDejaDelivree_refusee() {
        ordonnance(StatutOrdonnance.PARTIELLEMENT_DELIVREE);

        assertThatThrownBy(() -> service.annuler(7L, "medecin-karim", null))
                .isInstanceOf(tn.esprit.medivault.ordonnance.exceptions.OrdonnanceNonAnnulableException.class)
                .hasMessageContaining("délivrée");
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void annulation_parUnAutreMedecin_refusee() {
        ordonnance(StatutOrdonnance.VALIDEE);

        assertThatThrownBy(() -> service.annuler(7L, "medecin-sami", null))
                .isInstanceOf(tn.esprit.medivault.ordonnance.exceptions.OrdonnanceNonAnnulableException.class)
                .hasMessageContaining("prescripteur");
        verify(repository, never()).save(any(Ordonnance.class));
    }

    @Test
    void annulation_rabbitMqArrete_annulationGardee() {
        ordonnance(StatutOrdonnance.EN_ATTENTE_VERIFICATION);
        when(repository.save(any(Ordonnance.class))).thenAnswer(i -> i.getArgument(0));
        doThrow(new org.springframework.amqp.AmqpConnectException(new ConnectException("arrêté")))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class));

        assertThat(service.annuler(7L, null, null).getStatut()).isEqualTo("ANNULEE");
    }

    @Test
    void pharmacien_neModifiePasUneOrdonnanceAnnulee() {
        ordonnance(StatutOrdonnance.ANNULEE);

        assertThatThrownBy(() -> service.modifierStatut(7L, StatutOrdonnance.DELIVREE))
                .isInstanceOf(tn.esprit.medivault.ordonnance.exceptions.OrdonnanceNonAnnulableException.class);
        verify(repository, never()).save(any(Ordonnance.class));
    }

    @Test
    void repli_patientSansDossier404_aucuneAllergie_pasUnePanne() {
        Request requete = Request.create(Request.HttpMethod.GET, "/x", Map.of(), null, StandardCharsets.UTF_8, null);
        FeignException introuvable = new FeignException.NotFound("404", requete, null, Map.of());

        AllergieResponseDTO r = new DossierClientFallbackFactory().create(introuvable).getAllergies("patient-nouveau");

        assertThat(r.getAllergies()).isEmpty();
    }

    @Test
    void repli_dossierServiceInjoignable_serviceIndisponible() {
        assertThatThrownBy(() -> new DossierClientFallbackFactory().create(new ConnectException("refus")).getAllergies("p"))
                .isInstanceOf(ServiceIndisponibleException.class);
    }

    @Test
    void statut_dateDepassee_afficheExpireeSansAttendreLaNuit() {
        Ordonnance o = new Ordonnance();
        o.setStatut(StatutOrdonnance.VALIDEE);
        o.setDateExpiration(LocalDate.now().minusDays(1));
        assertThat(OrdonnanceService.statutEffectif(o, LocalDate.now())).isEqualTo(StatutOrdonnance.EXPIREE);

        o.setStatut(StatutOrdonnance.DELIVREE);                       // déjà délivrée : reste DELIVREE
        assertThat(OrdonnanceService.statutEffectif(o, LocalDate.now())).isEqualTo(StatutOrdonnance.DELIVREE);
    }

    @Test
    void pharmacien_neChoisitPasExpiree_niNeModifieUneOrdonnanceExpiree() {
        Ordonnance o = new Ordonnance();
        o.setId(4L);
        o.setCode("ORD-2026-0004");
        o.setStatut(StatutOrdonnance.VALIDEE);
        o.setDateExpiration(LocalDate.now().minusDays(1));
        when(repository.findById(4L)).thenReturn(java.util.Optional.of(o));

        assertThatThrownBy(() -> service.modifierStatut(4L, StatutOrdonnance.EXPIREE))
                .isInstanceOf(tn.esprit.medivault.ordonnance.exceptions.OrdonnanceExpireeException.class)
                .hasMessageContaining("automatique");
        assertThatThrownBy(() -> service.modifierStatut(4L, StatutOrdonnance.DELIVREE))
                .isInstanceOf(tn.esprit.medivault.ordonnance.exceptions.OrdonnanceExpireeException.class);
        verify(repository, never()).save(any(Ordonnance.class));
    }

    @Test
    void expiration_ordonnancePerimee_passeExpireeEtPubliee() {
        Ordonnance o = new Ordonnance();
        o.setId(9L);
        o.setCode("ORD-2026-0009");
        o.setPatientId("patient-ahmed");
        o.setStatut(StatutOrdonnance.VALIDEE);
        o.setDateExpiration(LocalDate.now().minusDays(1));
        when(repository.findByStatutInAndDateExpirationBefore(anyCollection(), any(LocalDate.class))).thenReturn(List.of(o));

        int nombre = service.expirerOrdonnances(LocalDate.now());

        assertThat(nombre).isEqualTo(1);
        assertThat(o.getStatut()).isEqualTo(StatutOrdonnance.EXPIREE);
        verify(rabbitTemplate).convertAndSend(eq(RabbitConfig.EXCHANGE), eq(RabbitConfig.ROUTING_KEY_STATUT_MODIFIE), any(Object.class));
    }
}
