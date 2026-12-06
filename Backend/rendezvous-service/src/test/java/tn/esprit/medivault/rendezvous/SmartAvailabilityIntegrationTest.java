package tn.esprit.medivault.rendezvous;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.medivault.rendezvous.client.AnalyseClient;
import tn.esprit.medivault.rendezvous.client.UserClient;
import tn.esprit.medivault.rendezvous.dto.*;
import tn.esprit.medivault.rendezvous.entity.Creneau;
import tn.esprit.medivault.rendezvous.enums.*;
import tn.esprit.medivault.rendezvous.event.*;
import tn.esprit.medivault.rendezvous.messaging.ConsultationAjouteeListener;
import tn.esprit.medivault.rendezvous.repository.*;
import tn.esprit.medivault.rendezvous.service.IIndisponibiliteService;
import tn.esprit.medivault.rendezvous.service.IRendezvousService;
import tn.esprit.medivault.rendezvous.service.IWaitlistService;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
class SmartAvailabilityIntegrationTest {

    @Autowired
    private IIndisponibiliteService indisponibiliteService;

    @Autowired
    private IRendezvousService rendezvousService;

    @Autowired
    private IWaitlistService waitlistService;

    @Autowired
    private IndisponibiliteRepository indisponibiliteRepository;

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
    private EvenementConsommeRepository evenementConsommeRepository;

    @Autowired
    private ConsultationAjouteeListener consultationAjouteeListener;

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
        reset(rabbitTemplate, userClient, analyseClient);
    }

    private LocalDate prochainJour(DayOfWeek jour) {
        return LocalDate.now().plusDays(1).with(TemporalAdjusters.nextOrSame(jour));
    }

    @Test
    void test01_bloquerJourneeEntiereSansRendezVous() {
        LocalDate lundi = prochainJour(DayOfWeek.MONDAY);
        CreneauResponse matin = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi, LocalTime.of(9, 0)),
                LocalDateTime.of(lundi, LocalTime.of(9, 30))));
        CreneauResponse aprem = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi, LocalTime.of(15, 0)),
                LocalDateTime.of(lundi, LocalTime.of(15, 30))));

        IndisponibiliteResponse resp = indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(lundi, LocalTime.of(0, 0)))
                        .dateFin(LocalDateTime.of(lundi, LocalTime.of(23, 59)))
                        .motif("Absence exceptionnelle")
                        .build(),
                "medecin-sami", "MEDECIN");

        assertThat(resp.getStatut()).isEqualTo(StatutIndisponibilite.ACTIVE);
        assertThat(resp.getNombreCreneauxBloques()).isEqualTo(2);
        assertThat(resp.getNombreRendezVousImpactes()).isZero();
        assertThat(rendezvousService.getCreneauxLibres("medecin-sami", lundi)).isEmpty();
        assertThat(creneauRepository.findById(matin.getId()).orElseThrow().estBloque()).isTrue();
        assertThat(creneauRepository.findById(aprem.getId()).orElseThrow().estBloque()).isTrue();
    }

    @Test
    void test02_bloquerPlageHorairePrecise() {
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse matinLibre = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(10, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(10, 30))));
        CreneauResponse reunionBloquee = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))));

        IndisponibiliteResponse resp = indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mercredi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(mercredi, LocalTime.of(17, 0)))
                        .motif("Réunion")
                        .build(),
                "medecin-sami", "MEDECIN");

        assertThat(resp.getNombreCreneauxBloques()).isEqualTo(1);
        List<CreneauResponse> libres = rendezvousService.getCreneauxLibres("medecin-sami", mercredi);
        assertThat(libres).extracting(CreneauResponse::getId).containsExactly(matinLibre.getId());
        assertThat(creneauRepository.findById(reunionBloquee.getId()).orElseThrow().estLibre()).isFalse();
    }

    @Test
    void test03_bloquerPlusieursJoursConsecutifs() {
        LocalDate debut = LocalDate.now().plusDays(3);
        LocalDate fin = debut.plusDays(4);

        CreneauResponse c1 = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-amine", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(debut, LocalTime.of(9, 0)),
                LocalDateTime.of(debut, LocalTime.of(9, 30))));
        CreneauResponse c2 = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-amine", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(fin, LocalTime.of(11, 0)),
                LocalDateTime.of(fin, LocalTime.of(11, 30))));

        IndisponibiliteResponse conge = indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-amine")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(debut, LocalTime.of(0, 0)))
                        .dateFin(LocalDateTime.of(fin, LocalTime.of(23, 59)))
                        .motif("Congé")
                        .build(),
                "medecin-amine", "MEDECIN");

        assertThat(conge.getNombreCreneauxBloques()).isEqualTo(2);
        assertThat(creneauRepository.findById(c1.getId()).orElseThrow().estLibre()).isFalse();
        assertThat(creneauRepository.findById(c2.getId()).orElseThrow().estLibre()).isFalse();
    }

    @Test
    void test04_bloquerPeriodeAvecRdvConfirmes_ApercuConfirmationEtReprogrammation() {
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneauInitial = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))));
        CreneauResponse creneauAlternatif = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi.plusDays(1), LocalTime.of(10, 0)),
                LocalDateTime.of(mercredi.plusDays(1), LocalTime.of(10, 30))));

        RendezVousResponse rdv = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-ahmed", creneauInitial.getId(), "Suivi", null, null));

        // 1) Aperçu avant validation
        List<RendezVousResponse> apercu = indisponibiliteService.apercuRendezVousImpactes(
                "medecin-sami",
                LocalDateTime.of(mercredi, LocalTime.of(14, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(17, 0)),
                "medecin-sami", "MEDECIN");
        assertThat(apercu).hasSize(1);

        // 2) Sans confirmation explicite -> 409 Conflict
        assertThatThrownBy(() -> indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mercredi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(mercredi, LocalTime.of(17, 0)))
                        .motif("Urgence")
                        .confirmerImpact(false)
                        .build(),
                "medecin-sami", "MEDECIN"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        // 3) Après confirmation -> RDV passe A_REPROGRAMMER
        IndisponibiliteResponse indispo = indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mercredi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(mercredi, LocalTime.of(17, 0)))
                        .motif("Urgence")
                        .confirmerImpact(true)
                        .build(),
                "medecin-sami", "MEDECIN");

        assertThat(indispo.getNombreRendezVousImpactes()).isEqualTo(1);
        assertThat(rendezvousService.getRendezVousById(rdv.getId()).getStatut()).isEqualTo(StatutRdv.A_REPROGRAMMER);

        // 4) Le patient consulte les alternatives et reprogramme -> historique initial conservé (REPROGRAMME)
        List<CreneauResponse> alternatifs = rendezvousService.getCreneauxAlternatifs(rdv.getId());
        assertThat(alternatifs).extracting(CreneauResponse::getId).containsExactly(creneauAlternatif.getId());

        RendezVousResponse nouveau = rendezvousService.reprogrammerRendezVous(
                rdv.getId(), creneauAlternatif.getId(), "patient-ahmed", "PATIENT");
        assertThat(nouveau.getStatut()).isEqualTo(StatutRdv.CONFIRME);
        assertThat(nouveau.getReprogrammeDepuisId()).isEqualTo(rdv.getId());

        RendezVousResponse historique = rendezvousService.getRendezVousById(rdv.getId());
        assertThat(historique.getStatut()).isEqualTo(StatutRdv.REPROGRAMME);
        assertThat(historique.getNouveauRendezVousId()).isEqualTo(nouveau.getId());
    }

    @Test
    void test05_empecherReservationSurCreneauBloque() {
        LocalDate mardi = prochainJour(DayOfWeek.TUESDAY);
        CreneauResponse c = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mardi, LocalTime.of(10, 0)),
                LocalDateTime.of(mardi, LocalTime.of(10, 30))));

        indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mardi, LocalTime.of(9, 0)))
                        .dateFin(LocalDateTime.of(mardi, LocalTime.of(12, 0)))
                        .motif("Formation")
                        .build(),
                "medecin-sami", "MEDECIN");

        assertThatThrownBy(() -> rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-ahmed", c.getId(), "Consultation", null, null)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void test06_refuserIndisponibiliteChevauchante() {
        LocalDate jeudi = prochainJour(DayOfWeek.THURSDAY);
        indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(jeudi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(jeudi, LocalTime.of(17, 0)))
                        .motif("Réunion")
                        .build(),
                "medecin-sami", "MEDECIN");

        assertThatThrownBy(() -> indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(jeudi, LocalTime.of(16, 0)))
                        .dateFin(LocalDateTime.of(jeudi, LocalTime.of(18, 0)))
                        .motif("Autre réunion")
                        .build(),
                "medecin-sami", "MEDECIN"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void test07_et_08_annulerIndisponibiliteFutureEtRetourDisponibilite() {
        LocalDate vendredi = prochainJour(DayOfWeek.FRIDAY);
        CreneauResponse c = rendezvousService.creerCreneau(new CreneauRequest(
                "labo-biolab", TypeProfessionnel.LABORANTIN,
                LocalDateTime.of(vendredi, LocalTime.of(9, 0)),
                LocalDateTime.of(vendredi, LocalTime.of(9, 30))));

        IndisponibiliteResponse indispo = indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("labo-biolab")
                        .typeProfessionnel(TypeProfessionnel.LABORANTIN)
                        .dateDebut(LocalDateTime.of(vendredi, LocalTime.of(8, 0)))
                        .dateFin(LocalDateTime.of(vendredi, LocalTime.of(12, 0)))
                        .motif("Formation")
                        .build(),
                "labo-biolab", "LABORANTIN");

        assertThat(rendezvousService.getCreneauxLibres("labo-biolab", vendredi)).isEmpty();

        IndisponibiliteResponse annulee = indisponibiliteService.annulerIndisponibilite(
                indispo.getId(), "labo-biolab", "LABORANTIN");

        assertThat(annulee.getStatut()).isEqualTo(StatutIndisponibilite.ANNULEE);
        List<CreneauResponse> libres = rendezvousService.getCreneauxLibres("labo-biolab", vendredi);
        assertThat(libres).extracting(CreneauResponse::getId).containsExactly(c.getId());
        assertThat(creneauRepository.findById(c.getId()).orElseThrow().estLibre()).isTrue();
    }

    @Test
    void test09_integrationSmartWaitlist_IgnoreBloqueEtReproposeApresAnnulation() {
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);

        // 1) Indisponibilité active sur mercredi 14h-17h
        IndisponibiliteResponse indispo = indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mercredi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(mercredi, LocalTime.of(17, 0)))
                        .motif("Réunion")
                        .build(),
                "medecin-sami", "MEDECIN");

        // 2) Un créneau préexistant (ou annulé) est bloqué par l'indisponibilité -> ne doit pas être créé ou proposé
        // On crée d'abord la demande Waitlist
        DemandeAttenteResponse ahmed = waitlistService.rejoindreWaitlist(DemandeAttenteRequest.builder()
                .patientId("patient-ahmed")
                .professionnelId("medecin-sami")
                .typeProfessionnel(TypeProfessionnel.MEDECIN)
                .dateDebutSouhaitee(LocalDate.now())
                .dateFinSouhaitee(LocalDate.now().plusDays(15))
                .joursPreferes(Set.of(DayOfWeek.WEDNESDAY))
                .heureDebut(LocalTime.of(14, 0))
                .heureFin(LocalTime.of(18, 0))
                .preferenceMoment(PreferenceMoment.APRES_MIDI)
                .motif("Suivi")
                .build());

        // Annuler temporairement pour créer un créneau 15h00, puis le re-bloquer comme s'il existait avant
        indisponibiliteService.annulerIndisponibilite(indispo.getId(), "medecin-sami", "MEDECIN");
        // Créer un créneau à 15h00 sans demande active -> d'abord annuler/recréer proprement
        waitlistService.annulerDemande(ahmed.getId(), "patient-ahmed", "PATIENT");
        CreneauResponse creneau15h = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))));

        IndisponibiliteResponse indispo2 = indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mercredi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(mercredi, LocalTime.of(17, 0)))
                        .motif("Réunion")
                        .build(),
                "medecin-sami", "MEDECIN");

        DemandeAttenteResponse patient2 = waitlistService.rejoindreWaitlist(DemandeAttenteRequest.builder()
                .patientId("patient-2")
                .professionnelId("medecin-sami")
                .typeProfessionnel(TypeProfessionnel.MEDECIN)
                .dateDebutSouhaitee(LocalDate.now())
                .dateFinSouhaitee(LocalDate.now().plusDays(15))
                .joursPreferes(Set.of(DayOfWeek.WEDNESDAY))
                .heureDebut(LocalTime.of(14, 0))
                .heureFin(LocalTime.of(18, 0))
                .preferenceMoment(PreferenceMoment.APRES_MIDI)
                .motif("Suivi")
                .build());

        // Tant que l'indisponibilité est active, le moteur ignore le créneau bloqué
        waitlistService.rechercherEtProposerPourCreneau(creneau15h.getId());
        assertThat(waitlistService.getDemandeById(patient2.getId(), "patient-2", "PATIENT").getStatut())
                .isEqualTo(StatutDemandeAttente.EN_ATTENTE);

        // Quand l'indisponibilité est annulée, le créneau 15h est immédiatement proposé au patient FIFO
        indisponibiliteService.annulerIndisponibilite(indispo2.getId(), "medecin-sami", "MEDECIN");

        DemandeAttenteResponse etatApresAnnulation = waitlistService.getDemandeById(patient2.getId(), "patient-2", "PATIENT");
        assertThat(etatApresAnnulation.getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);
        assertThat(etatApresAnnulation.getCreneauProposeId()).isEqualTo(creneau15h.getId());
    }

    @Test
    void test10_notificationsPatientsImpactesEtEvenementsRabbitMQ() {
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))));
        RendezVousResponse rdv = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-ahmed", creneau.getId(), "Suivi", null, null));

        indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mercredi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(mercredi, LocalTime.of(17, 0)))
                        .motif("Urgence")
                        .build(),
                "medecin-sami", "MEDECIN");

        List<NotificationAttenteResponse> notifs = waitlistService.getNotificationsPatient("patient-ahmed");
        assertThat(notifs).hasSize(1);
        assertThat(notifs.get(0).getType()).isEqualTo("REPROGRAMMATION");
        assertThat(notifs.get(0).getMessage()).contains("reprogrammé");

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq("medivault.events"), eq("indisponibilite.creee"), any(Object.class));
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq("medivault.events"), eq("rendezvous.a-reprogrammer"), any(Object.class));

        // Refus explicite sans suppression silencieuse
        RendezVousResponse apresRefus = rendezvousService.refuserReprogrammation(rdv.getId(), "patient-ahmed", "PATIENT");
        assertThat(apresRefus.getStatut()).isEqualTo(StatutRdv.A_REPROGRAMMER);
        assertThat(apresRefus.isReprogrammationRefusee()).isTrue();
    }

    @Test
    void test11_professionnelNePeutPasGererDisponibilitesDunAutre() {
        LocalDate lundi = prochainJour(DayOfWeek.MONDAY);
        IndisponibiliteResponse indispo = indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(lundi, LocalTime.of(9, 0)))
                        .dateFin(LocalDateTime.of(lundi, LocalTime.of(12, 0)))
                        .motif("Congé")
                        .build(),
                "medecin-sami", "MEDECIN");

        // Un autre médecin tente de modifier ou annuler -> 403 Forbidden
        assertThatThrownBy(() -> indisponibiliteService.modifierIndisponibilite(
                indispo.getId(),
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .dateDebut(LocalDateTime.of(lundi, LocalTime.of(10, 0)))
                        .dateFin(LocalDateTime.of(lundi, LocalTime.of(11, 0)))
                        .motif("Piratage")
                        .build(),
                "medecin-karim", "MEDECIN"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> indisponibiliteService.annulerIndisponibilite(
                indispo.getId(), "medecin-karim", "MEDECIN"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void test12_conflitsReservationsSimultaneesSurReprogrammation() throws Exception {
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneauInitial = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))));
        CreneauResponse creneauAlternatif = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi.plusDays(1), LocalTime.of(10, 0)),
                LocalDateTime.of(mercredi.plusDays(1), LocalTime.of(10, 30))));

        RendezVousResponse rdvImpacte = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-1", creneauInitial.getId(), "Suivi", null, null));

        indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mercredi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(mercredi, LocalTime.of(17, 0)))
                        .motif("Urgence")
                        .build(),
                "medecin-sami", "MEDECIN");

        // Patient 1 reprogramme sur creneauAlternatif en même temps que Patient 2 tente une réservation classique dessus
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch pret = new CountDownLatch(2);
        CountDownLatch depart = new CountDownLatch(1);

        Callable<Boolean> reprogrammation = () -> {
            pret.countDown();
            depart.await();
            try {
                rendezvousService.reprogrammerRendezVous(rdvImpacte.getId(), creneauAlternatif.getId(), "patient-1", "PATIENT");
                return true;
            } catch (Exception e) {
                return false;
            }
        };

        Callable<Boolean> reservationClassique = () -> {
            pret.countDown();
            depart.await();
            try {
                rendezvousService.prendreRendezVous(
                        new RendezVousRequest("patient-2", creneauAlternatif.getId(), "Consultation", null, null));
                return true;
            } catch (Exception e) {
                return false;
            }
        };

        Future<Boolean> f1 = pool.submit(reprogrammation);
        Future<Boolean> f2 = pool.submit(reservationClassique);
        assertThat(pret.await(5, TimeUnit.SECONDS)).isTrue();
        depart.countDown();

        int succes = (Boolean.TRUE.equals(f1.get(10, TimeUnit.SECONDS)) ? 1 : 0)
                + (Boolean.TRUE.equals(f2.get(10, TimeUnit.SECONDS)) ? 1 : 0);
        pool.shutdown();

        assertThat(succes).isEqualTo(1);
    }

    @Test
    void test13_evenementsSmartAvailabilityContiennentEventIdUuidEtRefusReprogrammationPublie() {
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse cr = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))));

        RendezVousResponse rdv = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-1", cr.getId(), "Suivi", null, null));

        indisponibiliteService.creerIndisponibilite(
                IndisponibiliteRequest.builder()
                        .professionnelId("medecin-sami")
                        .typeProfessionnel(TypeProfessionnel.MEDECIN)
                        .dateDebut(LocalDateTime.of(mercredi, LocalTime.of(14, 0)))
                        .dateFin(LocalDateTime.of(mercredi, LocalTime.of(17, 0)))
                        .motif("Réunion")
                        .build(),
                "medecin-sami", "MEDECIN");

        RendezVousResponse refuse = rendezvousService.refuserReprogrammation(rdv.getId(), "patient-1", "PATIENT");
        assertThat(refuse.isReprogrammationRefusee()).isTrue();
        assertThat(refuse.getStatut()).isEqualTo(StatutRdv.A_REPROGRAMMER);

        var indispoCaptor = org.mockito.ArgumentCaptor.forClass(IndisponibiliteCreeeEvent.class);
        var aReprogCaptor = org.mockito.ArgumentCaptor.forClass(RendezVousAReprogrammerEvent.class);
        var refusCaptor = org.mockito.ArgumentCaptor.forClass(RendezVousReprogrammationRefuseeEvent.class);

        verify(rabbitTemplate).convertAndSend(eq("medivault.events"), eq("indisponibilite.creee"), indispoCaptor.capture());
        verify(rabbitTemplate).convertAndSend(eq("medivault.events"), eq("rendezvous.a-reprogrammer"), aReprogCaptor.capture());
        verify(rabbitTemplate).convertAndSend(eq("medivault.events"), eq("rendezvous.reprogrammation-refusee"), refusCaptor.capture());

        assertThat(indispoCaptor.getValue().eventId()).isNotNull();
        assertThat(aReprogCaptor.getValue().eventId()).isNotNull();
        assertThat(refusCaptor.getValue().eventId()).isNotNull();
        assertThat(Set.of(
                indispoCaptor.getValue().eventId(),
                aReprogCaptor.getValue().eventId(),
                refusCaptor.getValue().eventId())).hasSize(3);
    }

    @Test
    void test14_consultationAjouteeListenerIdempotentSurDoublon() {
        LocalDate lundi = prochainJour(DayOfWeek.MONDAY);
        CreneauResponse cr1 = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi, LocalTime.of(9, 0)),
                LocalDateTime.of(lundi, LocalTime.of(9, 30))));
        CreneauResponse cr2 = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi.plusDays(1), LocalTime.of(9, 0)),
                LocalDateTime.of(lundi.plusDays(1), LocalTime.of(9, 30))));

        RendezVousResponse rdv1 = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-1", cr1.getId(), "Visite 1", null, null));
        RendezVousResponse rdv2 = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-1", cr2.getId(), "Visite 2", null, null));

        ConsultationAjouteeEvent event = new ConsultationAjouteeEvent(
                99L, "patient-1", "medecin-sami", List.of(), LocalDateTime.now());

        // Premier traitement : clôture uniquement le plus récent RDV (rdv2)
        consultationAjouteeListener.onConsultationAjoutee(event, "msg-99");
        // Doublon / redelivery RabbitMQ : doit être ignoré, rdv1 ne doit PAS être clôturé
        consultationAjouteeListener.onConsultationAjoutee(event, "msg-99");

        assertThat(rendezVousRepository.findById(rdv2.getId()).orElseThrow().getStatut()).isEqualTo(StatutRdv.TERMINE);
        assertThat(rendezVousRepository.findById(rdv1.getId()).orElseThrow().getStatut()).isEqualTo(StatutRdv.CONFIRME);
        assertThat(evenementConsommeRepository.existsById("CONSULTATION_AJOUTEE:99")).isTrue();
    }

    @Test
    void test15_consultationAjouteeListenerConcurrenceSimultaneeSansDoublonNiDlq() throws Exception {
        LocalDate lundi = prochainJour(DayOfWeek.MONDAY);
        CreneauResponse cr1 = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi, LocalTime.of(9, 0)),
                LocalDateTime.of(lundi, LocalTime.of(9, 30))));
        CreneauResponse cr2 = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi.plusDays(1), LocalTime.of(9, 0)),
                LocalDateTime.of(lundi.plusDays(1), LocalTime.of(9, 30))));

        RendezVousResponse rdv1 = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-1", cr1.getId(), "Visite 1", null, null));
        RendezVousResponse rdv2 = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-1", cr2.getId(), "Visite 2", null, null));

        ConsultationAjouteeEvent event = new ConsultationAjouteeEvent(
                150L, "patient-1", "medecin-sami", List.of(), LocalDateTime.now());

        int nbThreads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(nbThreads);
        CountDownLatch prets = new CountDownLatch(nbThreads);
        CountDownLatch depart = new CountDownLatch(1);
        List<Future<Throwable>> resultats = new java.util.ArrayList<>();

        for (int i = 0; i < nbThreads; i++) {
            final String msgId = "msg-concurrent-" + i;
            resultats.add(pool.submit(() -> {
                prets.countDown();
                depart.await();
                try {
                    consultationAjouteeListener.onConsultationAjoutee(event, msgId);
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            }));
        }

        assertThat(prets.await(5, TimeUnit.SECONDS)).isTrue();
        depart.countDown();

        for (Future<Throwable> f : resultats) {
            Throwable err = f.get(10, TimeUnit.SECONDS);
            assertThat(err).as("Aucun doublon concurrent ne doit lever d'exception ni partir en DLQ").isNull();
        }
        pool.shutdown();

        // Un seul traitement métier exécuté : seul rdv2 passe TERMINE, rdv1 reste CONFIRME
        assertThat(rendezVousRepository.findById(rdv2.getId()).orElseThrow().getStatut()).isEqualTo(StatutRdv.TERMINE);
        assertThat(rendezVousRepository.findById(rdv1.getId()).orElseThrow().getStatut()).isEqualTo(StatutRdv.CONFIRME);
        assertThat(evenementConsommeRepository.findAll()).hasSize(1);
        assertThat(evenementConsommeRepository.existsById("CONSULTATION_AJOUTEE:150")).isTrue();
    }
}
