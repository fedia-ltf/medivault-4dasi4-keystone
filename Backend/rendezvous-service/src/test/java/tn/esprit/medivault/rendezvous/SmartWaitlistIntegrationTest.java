package tn.esprit.medivault.rendezvous;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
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
import tn.esprit.medivault.rendezvous.entity.DemandeAttente;
import tn.esprit.medivault.rendezvous.entity.PropositionAttente;
import tn.esprit.medivault.rendezvous.entity.RendezVous;
import tn.esprit.medivault.rendezvous.enums.PreferenceMoment;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;
import tn.esprit.medivault.rendezvous.enums.StatutRdv;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;
import tn.esprit.medivault.rendezvous.repository.*;
import tn.esprit.medivault.rendezvous.service.IRendezvousService;
import tn.esprit.medivault.rendezvous.service.IWaitlistService;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
class SmartWaitlistIntegrationTest {

    @Autowired
    private IRendezvousService rendezvousService;

    @Autowired
    private IWaitlistService waitlistService;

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
    private IndisponibiliteRepository indisponibiliteRepository;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @MockitoBean
    private UserClient userClient;

    @MockitoBean
    private AnalyseClient analyseClient;

    @BeforeEach
    void nettoyerBase() {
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

    private DemandeAttenteRequest demandeMercrediJeudiApresMidi(String patientId, LocalDate debut, LocalDate fin) {
        return DemandeAttenteRequest.builder()
                .patientId(patientId)
                .professionnelId("medecin-sami")
                .typeProfessionnel(TypeProfessionnel.MEDECIN)
                .dateDebutSouhaitee(debut)
                .dateFinSouhaitee(fin)
                .joursPreferes(Set.of(DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY))
                .heureDebut(LocalTime.of(14, 0))
                .heureFin(LocalTime.of(18, 0))
                .preferenceMoment(PreferenceMoment.APRES_MIDI)
                .motif("Consultation de suivi")
                .build();
    }

    @Test
    void test01_rejoindreWaitlistMemeSiCreneauxDisponibles() {
        LocalDate lundi = prochainJour(DayOfWeek.MONDAY);
        rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi, LocalTime.of(9, 0)),
                LocalDateTime.of(lundi, LocalTime.of(9, 30))
        ));
        assertThat(rendezvousService.getCreneauxLibres("medecin-sami", null)).hasSize(1);

        DemandeAttenteResponse demande = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-ahmed", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        assertThat(demande.getId()).isNotNull();
        assertThat(demande.getStatut()).isEqualTo(StatutDemandeAttente.EN_ATTENTE);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq("medivault.events"), eq("waitlist.joined"), any(Object.class));
    }

    @Test
    void test02_definirJoursEtHorairesPrecis() {
        DemandeAttenteResponse demande = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-ahmed", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        assertThat(demande.getJoursPreferes()).containsExactlyInAnyOrder(DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY);
        assertThat(demande.getHeureDebut()).isEqualTo(LocalTime.of(14, 0));
        assertThat(demande.getHeureFin()).isEqualTo(LocalTime.of(18, 0));
        assertThat(demande.getPreferenceMoment()).isEqualTo(PreferenceMoment.APRES_MIDI);
    }

    @Test
    void test03_creneauCompatibleLibereApresAnnulationEstPropose() {
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        RendezVousResponse rdvOccupe = rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-autre", creneau.getId(), "Contrôle", null, null));

        DemandeAttenteResponse ahmed = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-ahmed", LocalDate.now(), LocalDate.now().plusDays(15))
        );
        assertThat(ahmed.getStatut()).isEqualTo(StatutDemandeAttente.EN_ATTENTE);

        // Un autre patient annule le mercredi à 15h00
        rendezvousService.annulerRendezVous(rdvOccupe.getId());

        DemandeAttenteResponse maj = waitlistService.getDemandeById(ahmed.getId(), "patient-ahmed", "PATIENT");
        assertThat(maj.getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);
        assertThat(maj.getCreneauProposeId()).isEqualTo(creneau.getId());
        assertThat(maj.getPropositionActive()).isNotNull();
        assertThat(maj.getPropositionActive().getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);

        // Le créneau est temporairement bloqué (non réservable par quelqu'un d'autre)
        assertThat(creneauRepository.findById(creneau.getId()).orElseThrow().estLibre()).isFalse();
        assertThat(waitlistService.getNotificationsPatient("patient-ahmed")).isNotEmpty();
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq("medivault.events"), eq("waitlist.proposed"), any(Object.class));
    }

    @Test
    void test04_nouveauCreneauCreeParProfessionnelDeclencheProposition() {
        DemandeAttenteResponse ahmed = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-ahmed", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        LocalDate jeudi = prochainJour(DayOfWeek.THURSDAY);
        CreneauResponse nouveauCreneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(jeudi, LocalTime.of(16, 0)),
                LocalDateTime.of(jeudi, LocalTime.of(16, 30))
        ));

        DemandeAttenteResponse maj = waitlistService.getDemandeById(ahmed.getId(), "patient-ahmed", "PATIENT");
        assertThat(maj.getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);
        assertThat(maj.getCreneauProposeId()).isEqualTo(nouveauCreneau.getId());
    }

    @Test
    void test05_creneauIncompatibleOuChevauchantNestPasPropose() {
        DemandeAttenteResponse ahmed = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-ahmed", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        // 1) Mauvais jour (lundi au lieu de mercredi/jeudi)
        LocalDate lundi = prochainJour(DayOfWeek.MONDAY);
        rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi, LocalTime.of(15, 0)),
                LocalDateTime.of(lundi, LocalTime.of(15, 30))
        ));

        // 2) Bon jour (mercredi) mais mauvaise heure (09h00 au lieu de 14h-18h)
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(9, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(9, 30))
        ));

        // 3) Bon jour et bonne heure, mais Ahmed a déjà un RDV confirmé à 15h00 chez un autre praticien
        CreneauResponse autrePraticien = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-autre", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));
        rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-ahmed", autrePraticien.getId(), "Autre RDV", null, null));

        rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        DemandeAttenteResponse maj = waitlistService.getDemandeById(ahmed.getId(), "patient-ahmed", "PATIENT");
        assertThat(maj.getStatut()).isEqualTo(StatutDemandeAttente.EN_ATTENTE);
        assertThat(maj.getCreneauProposeId()).isNull();
    }

    @Test
    void test06_plusieursPatientsEligiblesRespectentOrdreFIFO() {
        DemandeAttenteResponse premier = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-1", LocalDate.now(), LocalDate.now().plusDays(15))
        );
        DemandeAttenteResponse deuxieme = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-2", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        // Garantir un ordre d'inscription strictement distinct
        DemandeAttente d1 = demandeAttenteRepository.findById(premier.getId()).orElseThrow();
        d1.setDateInscription(LocalDateTime.now().minusMinutes(10));
        demandeAttenteRepository.saveAndFlush(d1);

        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        DemandeAttenteResponse etat1 = waitlistService.getDemandeById(premier.getId(), "patient-1", "PATIENT");
        DemandeAttenteResponse etat2 = waitlistService.getDemandeById(deuxieme.getId(), "patient-2", "PATIENT");

        assertThat(etat1.getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);
        assertThat(etat1.getCreneauProposeId()).isEqualTo(creneau.getId());
        assertThat(etat2.getStatut()).isEqualTo(StatutDemandeAttente.EN_ATTENTE);
        assertThat(etat2.getCreneauProposeId()).isNull();
    }

    @Test
    void test07_premierPatientAccepteEtRdvConfirme() {
        DemandeAttenteResponse ahmed = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-ahmed", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        RendezVousResponse rdv = waitlistService.accepterProposition(ahmed.getId(), "patient-ahmed", "PATIENT");

        assertThat(rdv.getStatut()).isEqualTo(StatutRdv.CONFIRME);
        assertThat(rdv.getPatientId()).isEqualTo("patient-ahmed");
        assertThat(rdv.getCreneauId()).isEqualTo(creneau.getId());

        DemandeAttenteResponse demandeFinale = waitlistService.getDemandeById(ahmed.getId(), "patient-ahmed", "PATIENT");
        assertThat(demandeFinale.getStatut()).isEqualTo(StatutDemandeAttente.ACCEPTEE);
        assertThat(demandeFinale.getRendezVousConfirmeId()).isEqualTo(rdv.getId());
        assertThat(demandeFinale.getPropositions().get(0).getStatut()).isEqualTo(StatutDemandeAttente.ACCEPTEE);

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("medivault.events"), eq("rendezvous.confirme"), any(Object.class), any(MessagePostProcessor.class));
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq("medivault.events"), eq("waitlist.accepted"), any(Object.class));
    }

    @Test
    void test08_premierPatientRefuse_DemandeResteEnAttenteEtSuivantRecoitProposition() {
        DemandeAttenteResponse premier = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-1", LocalDate.now(), LocalDate.now().plusDays(15))
        );
        DemandeAttente d1 = demandeAttenteRepository.findById(premier.getId()).orElseThrow();
        d1.setDateInscription(LocalDateTime.now().minusMinutes(10));
        demandeAttenteRepository.saveAndFlush(d1);

        DemandeAttenteResponse deuxieme = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-2", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneau1 = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        // Patient 1 refuse la proposition
        DemandeAttenteResponse apresRefus1 = waitlistService.refuserProposition(premier.getId(), "patient-1", "PATIENT");

        // Sa demande principale RESTE EN_ATTENTE, mais sa proposition est REFUSEE
        assertThat(apresRefus1.getStatut()).isEqualTo(StatutDemandeAttente.EN_ATTENTE);
        assertThat(apresRefus1.getCreneauProposeId()).isNull();
        assertThat(apresRefus1.getPropositions()).hasSize(1);
        assertThat(apresRefus1.getPropositions().get(0).getStatut()).isEqualTo(StatutDemandeAttente.REFUSEE);

        // Patient 2 reçoit immédiatement la proposition sur creneau1
        DemandeAttenteResponse etat2 = waitlistService.getDemandeById(deuxieme.getId(), "patient-2", "PATIENT");
        assertThat(etat2.getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);
        assertThat(etat2.getCreneauProposeId()).isEqualTo(creneau1.getId());

        // Et si un autre créneau compatible arrive ensuite, Patient 1 reste éligible (FIFO) !
        LocalDate jeudi = prochainJour(DayOfWeek.THURSDAY);
        CreneauResponse creneau2 = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(jeudi, LocalTime.of(16, 0)),
                LocalDateTime.of(jeudi, LocalTime.of(16, 30))
        ));

        DemandeAttenteResponse etat1ApresCreneau2 = waitlistService.getDemandeById(premier.getId(), "patient-1", "PATIENT");
        assertThat(etat1ApresCreneau2.getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);
        assertThat(etat1ApresCreneau2.getCreneauProposeId()).isEqualTo(creneau2.getId());
    }

    @Test
    void test09_propositionExpireAutomatiquementEtPasseAuSuivant() {
        DemandeAttenteResponse premier = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-1", LocalDate.now(), LocalDate.now().plusDays(15))
        );
        DemandeAttente d1 = demandeAttenteRepository.findById(premier.getId()).orElseThrow();
        d1.setDateInscription(LocalDateTime.now().minusMinutes(10));
        demandeAttenteRepository.saveAndFlush(d1);

        DemandeAttenteResponse deuxieme = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-2", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        // Simuler le dépassement du délai de 15 minutes
        PropositionAttente prop1 = propositionAttenteRepository
                .findByDemandeAttenteIdOrderByDatePropositionDescIdDesc(premier.getId()).get(0);
        prop1.setDateExpiration(LocalDateTime.now().minusMinutes(1));
        propositionAttenteRepository.saveAndFlush(prop1);

        DemandeAttente demande1 = demandeAttenteRepository.findById(premier.getId()).orElseThrow();
        demande1.setDateExpirationProposition(LocalDateTime.now().minusMinutes(1));
        demandeAttenteRepository.saveAndFlush(demande1);

        int nbExpirees = waitlistService.expirerPropositionsEchues();
        assertThat(nbExpirees).isEqualTo(1);

        DemandeAttenteResponse etat1 = waitlistService.getDemandeById(premier.getId(), "patient-1", "PATIENT");
        assertThat(etat1.getPropositions().get(0).getStatut()).isEqualTo(StatutDemandeAttente.EXPIREE);

        DemandeAttenteResponse etat2 = waitlistService.getDemandeById(deuxieme.getId(), "patient-2", "PATIENT");
        assertThat(etat2.getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);
        assertThat(etat2.getCreneauProposeId()).isEqualTo(creneau.getId());

        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq("medivault.events"), eq("waitlist.expired"), any(Object.class));
    }

    @Test
    void test10_patientAnnuleSaDemande_LiberePropositionEtPasseAuSuivant() {
        DemandeAttenteResponse premier = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-1", LocalDate.now(), LocalDate.now().plusDays(15))
        );
        DemandeAttente d1 = demandeAttenteRepository.findById(premier.getId()).orElseThrow();
        d1.setDateInscription(LocalDateTime.now().minusMinutes(10));
        demandeAttenteRepository.saveAndFlush(d1);

        DemandeAttenteResponse deuxieme = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-2", LocalDate.now(), LocalDate.now().plusDays(15))
        );

        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        DemandeAttenteResponse annulee = waitlistService.annulerDemande(premier.getId(), "patient-1", "PATIENT");
        assertThat(annulee.getStatut()).isEqualTo(StatutDemandeAttente.ANNULEE);

        DemandeAttenteResponse etat2 = waitlistService.getDemandeById(deuxieme.getId(), "patient-2", "PATIENT");
        assertThat(etat2.getStatut()).isEqualTo(StatutDemandeAttente.PROPOSE);
        assertThat(etat2.getCreneauProposeId()).isEqualTo(creneau.getId());
    }

    @Test
    void test11_acceptationConcurrenteSurMemeCreneau_UnSeulReussit() throws Exception {
        DemandeAttenteResponse ahmed = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-ahmed", LocalDate.now(), LocalDate.now().plusDays(15))
        );
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        // Un 2e patient tente de forcer une acceptation concurrente / double clic simultané sur le même créneau
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch pret = new CountDownLatch(2);
        CountDownLatch depart = new CountDownLatch(1);

        Callable<Boolean> tacheAcceptation1 = () -> {
            pret.countDown();
            depart.await();
            try {
                waitlistService.accepterProposition(ahmed.getId(), "patient-ahmed", "PATIENT");
                return true;
            } catch (Exception e) {
                return false;
            }
        };

        Callable<Boolean> tacheAcceptation2 = () -> {
            pret.countDown();
            depart.await();
            try {
                waitlistService.accepterProposition(ahmed.getId(), "patient-ahmed", "PATIENT");
                return true;
            } catch (Exception e) {
                return false;
            }
        };

        List<Future<Boolean>> futures = new ArrayList<>();
        futures.add(pool.submit(tacheAcceptation1));
        futures.add(pool.submit(tacheAcceptation2));
        assertThat(pret.await(5, TimeUnit.SECONDS)).isTrue();
        depart.countDown();

        int succes = 0;
        for (Future<Boolean> f : futures) {
            if (Boolean.TRUE.equals(f.get(10, TimeUnit.SECONDS))) {
                succes++;
            }
        }
        pool.shutdown();

        assertThat(succes).isEqualTo(1);
        List<RendezVous> rdvs = rendezVousRepository.findByCreneauProfessionnelId("medecin-sami");
        assertThat(rdvs).hasSize(1);
        assertThat(rdvs.get(0).getCreneau().getId()).isEqualTo(creneau.getId());
    }

    @Test
    void test12_creneauDejaReserveAuMomentAcceptation_Refuse409() {
        DemandeAttenteResponse ahmed = waitlistService.rejoindreWaitlist(
                demandeMercrediJeudiApresMidi("patient-ahmed", LocalDate.now(), LocalDate.now().plusDays(15))
        );
        LocalDate mercredi = prochainJour(DayOfWeek.WEDNESDAY);
        CreneauResponse creneauResp = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mercredi, LocalTime.of(15, 0)),
                LocalDateTime.of(mercredi, LocalTime.of(15, 30))
        ));

        // Vérifier d'abord que la réservation classique est refusée pendant le blocage temporaire
        assertThatThrownBy(() -> rendezvousService.prendreRendezVous(
                new RendezVousRequest("patient-intrus", creneauResp.getId(), "Urgence", null, null)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        // Simuler une réservation directe déjà présente en base sur le créneau au moment d'accepter
        Creneau creneauEntity = creneauRepository.findById(creneauResp.getId()).orElseThrow();
        RendezVous rdvExistant = RendezVous.builder()
                .patientId("patient-autre")
                .motif("Urgence")
                .statut(StatutRdv.CONFIRME)
                .creneau(creneauEntity)
                .build();
        creneauEntity.setRendezVous(rdvExistant);
        rendezVousRepository.saveAndFlush(rdvExistant);

        assertThatThrownBy(() -> waitlistService.accepterProposition(ahmed.getId(), "patient-ahmed", "PATIENT"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void test13_creneauxIndisponibles_ExclutCreneauxEtDatesDejaDisponiblesAvecPas30Min() {
        LocalDate lundi = prochainJour(DayOfWeek.MONDAY);
        LocalDate mardi = lundi.plusDays(1);

        // Sur lundi : tous les créneaux 08:00-10:00 sont libres (horaires du médecin configurés 08:00-10:00)
        when(userClient.getDisponibilites("medecin-sami")).thenReturn(
                DisponibilitesResponse.builder()
                        .id("medecin-sami")
                        .typeProfessionnel("MEDECIN")
                        .joursTravail(List.of("MONDAY", "TUESDAY"))
                        .heureDebut(LocalTime.of(8, 0))
                        .heureFin(LocalTime.of(10, 0))
                        .build()
        );

        // Lundi : 08:00, 08:30, 09:00, 09:30 tous libres -> date complètement dispo (ne doit pas apparaître)
        for (int h = 8; h < 10; h++) {
            rendezvousService.creerCreneau(new CreneauRequest("medecin-sami", TypeProfessionnel.MEDECIN,
                    LocalDateTime.of(lundi, LocalTime.of(h, 0)), LocalDateTime.of(lundi, LocalTime.of(h, 30))));
            rendezvousService.creerCreneau(new CreneauRequest("medecin-sami", TypeProfessionnel.MEDECIN,
                    LocalDateTime.of(lundi, LocalTime.of(h, 30)), LocalDateTime.of(lundi, LocalTime.of(h + 1, 0))));
        }

        // Mardi : 08:00 libre, 08:30 occupé, 09:00 et 09:30 non ouverts
        rendezvousService.creerCreneau(new CreneauRequest("medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mardi, LocalTime.of(8, 0)), LocalDateTime.of(mardi, LocalTime.of(8, 30))));
        CreneauResponse mardi0830 = rendezvousService.creerCreneau(new CreneauRequest("medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(mardi, LocalTime.of(8, 30)), LocalDateTime.of(mardi, LocalTime.of(9, 0))));
        rendezvousService.prendreRendezVous(new RendezVousRequest("patient-autre", mardi0830.getId(), "Consultation", null, null));

        List<CreneauIndisponibleResponse> indispo = waitlistService.getCreneauxIndisponibles("medecin-sami", lundi, mardi);

        // Lundi ne doit pas apparaître du tout ; sur Mardi, 08:00 libre est exclu, restent 08:30 (OCCUPE), 09:00 et 09:30 (NON_OUVERT)
        assertThat(indispo).noneMatch(c -> c.getDate().equals(lundi));
        assertThat(indispo).hasSize(3);
        assertThat(indispo).allMatch(c -> c.getDate().equals(mardi) && java.time.Duration.between(c.getDateDebut(), c.getDateFin()).toMinutes() == 30);
        assertThat(indispo.get(0).getDateDebut().toLocalTime()).isEqualTo(LocalTime.of(8, 30));
        assertThat(indispo.get(0).getRaison()).isEqualTo("OCCUPE");
    }

    @Test
    void test14_pauseDejeuner12hA14h_NonGenereNonReservableEtExclu() {
        LocalDate lundi = prochainJour(DayOfWeek.MONDAY);

        // 1) Création manuelle pendant la pause 12h00-14h00 refusée (400)
        assertThatThrownBy(() -> rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-sami", TypeProfessionnel.MEDECIN,
                LocalDateTime.of(lundi, LocalTime.of(12, 30)),
                LocalDateTime.of(lundi, LocalTime.of(13, 0)))))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        // 2) Génération sur une journée 08h00-16h00 saute complètement 12h00-14h00
        when(userClient.getDisponibilites("medecin-sami")).thenReturn(
                DisponibilitesResponse.builder()
                        .id("medecin-sami")
                        .typeProfessionnel("MEDECIN")
                        .joursTravail(List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"))
                        .heureDebut(LocalTime.of(8, 0))
                        .heureFin(LocalTime.of(16, 0))
                        .build()
        );
        List<CreneauResponse> generes = rendezvousService.genererCreneaux("medecin-sami");
        assertThat(generes).isNotEmpty();
        assertThat(generes).noneMatch(c ->
                c.getDateDebut().toLocalTime().isBefore(LocalTime.of(14, 0))
                        && c.getDateFin().toLocalTime().isAfter(LocalTime.of(12, 0)));

        // 3) Créneaux indisponibles (Option B) excluent aussi 12h00-14h00
        List<CreneauIndisponibleResponse> indispo = waitlistService.getCreneauxIndisponibles(
                "medecin-sami", LocalDate.now().plusDays(1), LocalDate.now().plusDays(14));
        assertThat(indispo).noneMatch(c ->
                c.getDateDebut().toLocalTime().isBefore(LocalTime.of(14, 0))
                        && c.getDateFin().toLocalTime().isAfter(LocalTime.of(12, 0)));

        // 4) Inscription en liste d'attente strictement entre 12h00 et 14h00 refusée (400)
        DemandeAttenteRequest demandePause = DemandeAttenteRequest.builder()
                .patientId("patient-ahmed")
                .professionnelId("medecin-sami")
                .typeProfessionnel(TypeProfessionnel.MEDECIN)
                .dateDebutSouhaitee(lundi)
                .dateFinSouhaitee(lundi.plusDays(7))
                .joursPreferes(Set.of(DayOfWeek.MONDAY))
                .heureDebut(LocalTime.of(12, 0))
                .heureFin(LocalTime.of(13, 30))
                .motif("Suivi")
                .build();
        assertThatThrownBy(() -> waitlistService.rejoindreWaitlist(demandePause))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void test15_reutilisationLigneRendezVousApresAnnulationGenereDeuxMessageIdsDistincts() {
        CreneauResponse creneau = rendezvousService.creerCreneau(new CreneauRequest(
                "medecin-karim", TypeProfessionnel.MEDECIN,
                LocalDateTime.now().plusDays(4).withHour(10).withMinute(0).withSecond(0).withNano(0),
                LocalDateTime.now().plusDays(4).withHour(10).withMinute(30).withSecond(0).withNano(0)));

        RendezVousRequest req1 = new RendezVousRequest();
        req1.setPatientId("patient-ahmed");
        req1.setCreneauId(creneau.getId());
        req1.setMotif("Première consultation");
        RendezVousResponse rdv1 = rendezvousService.prendreRendezVous(req1);

        rendezvousService.annulerRendezVous(rdv1.getId());

        RendezVousRequest req2 = new RendezVousRequest();
        req2.setPatientId("patient-sonia");
        req2.setCreneauId(creneau.getId());
        req2.setMotif("Nouvelle réservation sur créneau libéré");
        RendezVousResponse rdv2 = rendezvousService.prendreRendezVous(req2);

        // Même ligne RendezVous réutilisée (creneau_id unique)
        assertThat(rdv2.getId()).isEqualTo(rdv1.getId());

        rendezvousService.annulerRendezVous(rdv2.getId());

        ArgumentCaptor<MessagePostProcessor> confCaptor = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate, times(2)).convertAndSend(
                eq("medivault.events"), eq("rendezvous.confirme"), any(Object.class), confCaptor.capture());

        List<MessagePostProcessor> confProcessors = confCaptor.getAllValues();
        String msgId1 = extraireMessageId(confProcessors.get(0));
        String msgId1Retry = extraireMessageId(confProcessors.get(0));
        String msgId2 = extraireMessageId(confProcessors.get(1));

        assertThat(msgId1).isNotBlank();
        // Même MessagePostProcessor (retry producteur) => même messageId
        assertThat(msgId1Retry).isEqualTo(msgId1);
        // Deux confirmations distinctes sur le même rendezVousId => messageId différents
        assertThat(msgId2).isNotBlank().isNotEqualTo(msgId1);

        ArgumentCaptor<MessagePostProcessor> annCaptor = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate, times(2)).convertAndSend(
                eq("medivault.events"), eq("rendezvous.annule"), any(Object.class), annCaptor.capture());

        String annId1 = extraireMessageId(annCaptor.getAllValues().get(0));
        String annId2 = extraireMessageId(annCaptor.getAllValues().get(1));
        assertThat(annId1).isNotBlank();
        assertThat(annId2).isNotBlank().isNotEqualTo(annId1);
    }

    private String extraireMessageId(MessagePostProcessor processor) {
        Message msg = processor.postProcessMessage(new Message(new byte[0], new MessageProperties()));
        return msg.getMessageProperties().getMessageId();
    }
}
