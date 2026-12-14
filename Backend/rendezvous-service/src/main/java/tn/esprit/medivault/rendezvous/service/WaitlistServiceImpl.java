package tn.esprit.medivault.rendezvous.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.medivault.rendezvous.client.AnalyseClient;
import tn.esprit.medivault.rendezvous.client.UserClient;
import tn.esprit.medivault.rendezvous.dto.*;
import tn.esprit.medivault.rendezvous.entity.Creneau;
import tn.esprit.medivault.rendezvous.entity.DemandeAttente;
import tn.esprit.medivault.rendezvous.entity.NotificationAttente;
import tn.esprit.medivault.rendezvous.entity.PropositionAttente;
import tn.esprit.medivault.rendezvous.entity.RendezVous;
import tn.esprit.medivault.rendezvous.enums.PreferenceMoment;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;
import tn.esprit.medivault.rendezvous.enums.StatutRdv;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;
import tn.esprit.medivault.rendezvous.event.*;
import tn.esprit.medivault.rendezvous.messaging.RendezvousEventPublisher;
import tn.esprit.medivault.rendezvous.messaging.WaitlistNotificationStreamService;
import tn.esprit.medivault.rendezvous.repository.*;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class WaitlistServiceImpl implements IWaitlistService {

    private static final List<StatutDemandeAttente> STATUTS_DEMANDE_ACTIFS =
            List.of(StatutDemandeAttente.EN_ATTENTE, StatutDemandeAttente.PROPOSE);
    private static final List<StatutDemandeAttente> STATUTS_CRENEAU_EXCLU =
            List.of(StatutDemandeAttente.REFUSEE, StatutDemandeAttente.EXPIREE);
    private static final LocalTime SEUIL_APRES_MIDI = LocalTime.of(12, 30);
    private static final LocalTime PAUSE_DEJEUNER_DEBUT = LocalTime.of(12, 0);
    private static final LocalTime PAUSE_DEJEUNER_FIN = LocalTime.of(14, 0);
    private static final DateTimeFormatter FORMAT_DATE_FR = DateTimeFormatter.ofPattern("EEEE dd/MM", Locale.FRENCH);
    private static final DateTimeFormatter FORMAT_HEURE_FR = DateTimeFormatter.ofPattern("HH:mm");

    private final DemandeAttenteRepository demandeAttenteRepository;
    private final PropositionAttenteRepository propositionAttenteRepository;
    private final NotificationAttenteRepository notificationAttenteRepository;
    private final CreneauRepository creneauRepository;
    private final RendezVousRepository rendezVousRepository;
    private final IndisponibiliteRepository indisponibiliteRepository;
    private final UserClient userClient;
    private final AnalyseClient analyseClient;
    private final RendezvousEventPublisher eventPublisher;
    private final WaitlistNotificationStreamService notificationStreamService;

    @Value("${medivault.waitlist.proposal-expiration-minutes:15}")
    private long proposalExpirationMinutes = 15;

    @Override
    @Transactional
    public DemandeAttenteResponse rejoindreWaitlist(DemandeAttenteRequest request) {
        validerPreferences(request, null);

        DemandeAttente demande = DemandeAttente.builder()
                .patientId(request.getPatientId())
                .professionnelId(request.getProfessionnelId())
                .typeProfessionnel(request.getTypeProfessionnel())
                .dateDebutSouhaitee(request.getDateDebutSouhaitee())
                .dateFinSouhaitee(request.getDateFinSouhaitee())
                .joursPreferes(normaliserJours(request.getJoursPreferes()))
                .heureDebut(request.getHeureDebut())
                .heureFin(request.getHeureFin())
                .preferenceMoment(request.getPreferenceMoment() != null ? request.getPreferenceMoment() : PreferenceMoment.INDIFFERENT)
                .motif(request.getMotif().trim())
                .description(request.getDescription())
                .analyseId(request.getTypeProfessionnel() == TypeProfessionnel.LABORANTIN ? request.getAnalyseId() : null)
                .dateInscription(LocalDateTime.now())
                .statut(StatutDemandeAttente.EN_ATTENTE)
                .build();

        DemandeAttente saved = demandeAttenteRepository.save(demande);
        eventPublisher.publierWaitlistJoined(new WaitlistJoinedEvent(
                saved.getId(),
                saved.getPatientId(),
                saved.getProfessionnelId(),
                saved.getTypeProfessionnel().name(),
                saved.getDateDebutSouhaitee(),
                saved.getDateFinSouhaitee(),
                saved.getJoursPreferes(),
                saved.getHeureDebut(),
                saved.getHeureFin(),
                saved.getDateInscription()
        ));
        log.info("Demande Smart Waitlist #{} créée pour patient={} professionnel={}",
                saved.getId(), saved.getPatientId(), saved.getProfessionnelId());
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public DemandeAttenteResponse modifierDemande(Long demandeId, DemandeAttenteRequest request, String actorId, String actorRole) {
        DemandeAttente demande = demandeAttenteRepository.findByIdForUpdate(demandeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande d'attente introuvable"));

        verifierProprietaireOuAdmin(demande, actorId, actorRole);

        if (demande.getStatut() != StatutDemandeAttente.EN_ATTENTE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Seule une demande au statut EN_ATTENTE peut être modifiée (répondez d'abord à la proposition en cours)");
        }

        request.setPatientId(demande.getPatientId());
        validerPreferences(request, demande.getId());

        demande.setProfessionnelId(request.getProfessionnelId());
        demande.setTypeProfessionnel(request.getTypeProfessionnel());
        demande.setDateDebutSouhaitee(request.getDateDebutSouhaitee());
        demande.setDateFinSouhaitee(request.getDateFinSouhaitee());
        demande.setJoursPreferes(normaliserJours(request.getJoursPreferes()));
        demande.setHeureDebut(request.getHeureDebut());
        demande.setHeureFin(request.getHeureFin());
        demande.setPreferenceMoment(request.getPreferenceMoment() != null ? request.getPreferenceMoment() : PreferenceMoment.INDIFFERENT);
        demande.setMotif(request.getMotif().trim());
        demande.setDescription(request.getDescription());
        demande.setAnalyseId(request.getTypeProfessionnel() == TypeProfessionnel.LABORANTIN ? request.getAnalyseId() : null);

        DemandeAttente saved = demandeAttenteRepository.save(demande);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public DemandeAttenteResponse annulerDemande(Long demandeId, String actorId, String actorRole) {
        DemandeAttente demande = demandeAttenteRepository.findByIdForUpdate(demandeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande d'attente introuvable"));

        verifierProprietaireOuAdmin(demande, actorId, actorRole);

        if (demande.getStatut() == StatutDemandeAttente.ACCEPTEE
                || demande.getStatut() == StatutDemandeAttente.ANNULEE
                || demande.getStatut() == StatutDemandeAttente.TERMINEE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible d'annuler une demande au statut " + demande.getStatut());
        }

        Long creneauALibererId = null;
        if (demande.getStatut() == StatutDemandeAttente.PROPOSE) {
            creneauALibererId = demande.getCreneauProposeId();
            if (demande.getPropositionActiveId() != null) {
                propositionAttenteRepository.findByIdForUpdate(demande.getPropositionActiveId()).ifPresent(prop -> {
                    if (prop.getStatut() == StatutDemandeAttente.PROPOSE) {
                        prop.setStatut(StatutDemandeAttente.ANNULEE);
                        prop.setDateReponse(LocalDateTime.now());
                        propositionAttenteRepository.save(prop);
                    }
                });
            }
            if (creneauALibererId != null) {
                creneauRepository.findByIdForUpdate(creneauALibererId).ifPresent(creneau -> {
                    if (demande.getId().equals(creneau.getDemandeAttenteReserveeId())) {
                        creneau.libererReservationTemporaire();
                        creneauRepository.save(creneau);
                    }
                });
            }
        }

        demande.setStatut(StatutDemandeAttente.ANNULEE);
        demande.setCreneauProposeId(null);
        demande.setPropositionActiveId(null);
        demande.setDateExpirationProposition(null);
        DemandeAttente saved = demandeAttenteRepository.save(demande);

        if (creneauALibererId != null) {
            rechercherEtProposerPourCreneau(creneauALibererId);
        }

        log.info("Demande Smart Waitlist #{} annulée par {}", demandeId, actorId);
        return mapToResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DemandeAttenteResponse> getDemandesPatient(String patientId) {
        return demandeAttenteRepository.findByPatientIdOrderByDateInscriptionDescIdDesc(patientId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DemandeAttenteResponse> getDemandesProfessionnel(String professionnelId) {
        return demandeAttenteRepository.findByProfessionnelIdAndStatutInOrderByDateInscriptionAscIdAsc(
                        professionnelId, STATUTS_DEMANDE_ACTIFS)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DemandeAttenteResponse getDemandeById(Long demandeId, String actorId, String actorRole) {
        DemandeAttente demande = demandeAttenteRepository.findById(demandeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande d'attente introuvable"));
        if (!"ADMIN".equalsIgnoreCase(actorRole)
                && !"MEDECIN".equalsIgnoreCase(actorRole)
                && !"LABORANTIN".equalsIgnoreCase(actorRole)) {
            verifierProprietaireOuAdmin(demande, actorId, actorRole);
        } else if (("MEDECIN".equalsIgnoreCase(actorRole) || "LABORANTIN".equalsIgnoreCase(actorRole))
                && actorId != null && !actorId.equalsIgnoreCase(demande.getProfessionnelId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé à cette demande");
        }
        return mapToResponse(demande);
    }

    @Override
    @Transactional
    public RendezVousResponse accepterProposition(Long demandeId, String actorId, String actorRole) {
        DemandeAttente demande = demandeAttenteRepository.findByIdForUpdate(demandeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande d'attente introuvable"));

        verifierProprietaireOuAdmin(demande, actorId, actorRole);

        if (demande.getStatut() != StatutDemandeAttente.PROPOSE
                || demande.getCreneauProposeId() == null
                || demande.getPropositionActiveId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Aucune proposition active à accepter");
        }

        LocalDateTime maintenant = LocalDateTime.now();
        if (demande.getDateExpirationProposition() == null || !demande.getDateExpirationProposition().isAfter(maintenant)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette proposition a expiré");
        }

        PropositionAttente proposition = propositionAttenteRepository.findByIdForUpdate(demande.getPropositionActiveId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Proposition introuvable"));

        if (proposition.getStatut() != StatutDemandeAttente.PROPOSE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette proposition n'est plus active");
        }

        Creneau creneau = creneauRepository.findByIdForUpdate(demande.getCreneauProposeId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Créneau introuvable"));

        boolean aucunRdvActif = creneau.getRendezVous() == null || creneau.getRendezVous().getStatut() == StatutRdv.ANNULE;
        if (!aucunRdvActif) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce créneau est déjà réservé par un autre rendez-vous");
        }

        if (!demande.getId().equals(creneau.getDemandeAttenteReserveeId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce créneau n'est plus réservé pour cette demande");
        }

        if (rendezVousRepository.existsChevauchementPatient(
                demande.getPatientId(), StatutRdv.CONFIRME, creneau.getDateDebut(), creneau.getDateFin())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Vous avez déjà un rendez-vous confirmé sur cette plage horaire");
        }

        Long analyseId = null;
        if (creneau.getTypeProfessionnel() == TypeProfessionnel.LABORANTIN) {
            analyseId = validerAnalysePourPatient(demande.getAnalyseId(), demande.getPatientId());
        }
        if (estPendantPauseDejeuner(creneau.getDateDebut(), creneau.getDateFin())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce créneau est pendant la pause des professionnels (12h00 – 14h00)");
        }
        if (creneau.estBloque() || indisponibiliteRepository.existsChevauchementActif(
                creneau.getProfessionnelId(), creneau.getDateDebut(), creneau.getDateFin(), null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce créneau vient d'être bloqué par une indisponibilité du professionnel");
        }

        creneau.libererReservationTemporaire();

        RendezVous rdv = creneau.getRendezVous();
        if (rdv == null) {
            rdv = RendezVous.builder().creneau(creneau).build();
            creneau.setRendezVous(rdv);
        }
        rdv.setPatientId(demande.getPatientId());
        rdv.setMotif(demande.getMotif());
        rdv.setDescription(demande.getDescription());
        rdv.setStatut(StatutRdv.CONFIRME);
        rdv.setAnalyseId(analyseId);

        RendezVous savedRdv = rendezVousRepository.saveAndFlush(rdv);
        creneauRepository.save(creneau);

        proposition.setStatut(StatutDemandeAttente.ACCEPTEE);
        proposition.setDateReponse(maintenant);
        propositionAttenteRepository.save(proposition);

        demande.setStatut(StatutDemandeAttente.ACCEPTEE);
        demande.setRendezVousConfirmeId(savedRdv.getId());
        demande.setDateExpirationProposition(null);
        demandeAttenteRepository.save(demande);

        enregistrerEtDiffuserNotification(
                demande.getPatientId(),
                demande.getId(),
                proposition.getId(),
                creneau.getId(),
                "CONFIRMATION",
                "Rendez-vous confirmé",
                String.format("Votre rendez-vous du %s à %s est confirmé.",
                        creneau.getDateDebut().format(FORMAT_DATE_FR),
                        creneau.getDateDebut().format(FORMAT_HEURE_FR)),
                null
        );

        eventPublisher.publierRendezVousConfirme(new RendezVousConfirmeEvent(
                savedRdv.getId(),
                savedRdv.getPatientId(),
                creneau.getProfessionnelId(),
                creneau.getTypeProfessionnel().name(),
                savedRdv.getAnalyseId(),
                creneau.getDateDebut()
        ));

        eventPublisher.publierWaitlistAccepted(new WaitlistSlotAcceptedEvent(
                demande.getId(),
                proposition.getId(),
                creneau.getId(),
                savedRdv.getId(),
                demande.getPatientId(),
                creneau.getProfessionnelId(),
                creneau.getDateDebut()
        ));

        log.info("Proposition #{} acceptée -> RendezVous #{} confirmé pour patient={}",
                proposition.getId(), savedRdv.getId(), demande.getPatientId());

        return mapToRendezVousResponse(savedRdv);
    }

    @Override
    @Transactional
    public DemandeAttenteResponse refuserProposition(Long demandeId, String actorId, String actorRole) {
        DemandeAttente demande = demandeAttenteRepository.findByIdForUpdate(demandeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande d'attente introuvable"));

        verifierProprietaireOuAdmin(demande, actorId, actorRole);

        if (demande.getStatut() != StatutDemandeAttente.PROPOSE
                || demande.getCreneauProposeId() == null
                || demande.getPropositionActiveId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Aucune proposition active à refuser");
        }

        LocalDateTime maintenant = LocalDateTime.now();
        Long creneauId = demande.getCreneauProposeId();

        PropositionAttente proposition = propositionAttenteRepository.findByIdForUpdate(demande.getPropositionActiveId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Proposition introuvable"));

        proposition.setStatut(StatutDemandeAttente.REFUSEE);
        proposition.setDateReponse(maintenant);
        propositionAttenteRepository.saveAndFlush(proposition);

        creneauRepository.findByIdForUpdate(creneauId).ifPresent(creneau -> {
            if (demande.getId().equals(creneau.getDemandeAttenteReserveeId())) {
                creneau.libererReservationTemporaire();
                creneauRepository.saveAndFlush(creneau);
            }
        });

        // Décision métier validée : la demande principale revient EN_ATTENTE pour rester éligible aux futurs créneaux.
        demande.setStatut(StatutDemandeAttente.EN_ATTENTE);
        demande.setCreneauProposeId(null);
        demande.setPropositionActiveId(null);
        demande.setDateExpirationProposition(null);
        DemandeAttente saved = demandeAttenteRepository.saveAndFlush(demande);

        eventPublisher.publierWaitlistRejected(new WaitlistSlotRejectedEvent(
                demande.getId(),
                proposition.getId(),
                creneauId,
                demande.getPatientId(),
                demande.getProfessionnelId(),
                maintenant
        ));

        log.info("Proposition #{} refusée par {}. Demande #{} maintenue EN_ATTENTE, recherche du patient suivant pour créneau #{}",
                proposition.getId(), demande.getPatientId(), demande.getId(), creneauId);

        rechercherEtProposerPourCreneau(creneauId);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public void rechercherEtProposerPourCreneau(Long creneauId) {
        Creneau creneau = creneauRepository.findByIdForUpdate(creneauId).orElse(null);
        if (creneau == null) {
            return;
        }

        LocalDateTime maintenant = LocalDateTime.now();
        libererSiReservationExpireeInterne(creneau, maintenant);

        if (!creneau.estLibre() || !creneau.getDateDebut().isAfter(maintenant)
                || indisponibiliteRepository.existsChevauchementActif(
                        creneau.getProfessionnelId(), creneau.getDateDebut(), creneau.getDateFin(), null)) {
            return;
        }

        List<DemandeAttente> candidates = demandeAttenteRepository
                .findByProfessionnelIdAndStatutOrderByDateInscriptionAscIdAsc(
                        creneau.getProfessionnelId(), StatutDemandeAttente.EN_ATTENTE);

        for (DemandeAttente candidate : candidates) {
            if (!estCompatible(candidate, creneau, maintenant)) {
                continue;
            }

            DemandeAttente demandeVerrouillee = demandeAttenteRepository.findByIdForUpdate(candidate.getId()).orElse(null);
            if (demandeVerrouillee == null || demandeVerrouillee.getStatut() != StatutDemandeAttente.EN_ATTENTE) {
                continue;
            }

            LocalDateTime expiration = maintenant.plusMinutes(Math.max(1, proposalExpirationMinutes));
            PropositionAttente prop = propositionAttenteRepository.saveAndFlush(PropositionAttente.builder()
                    .demandeAttente(demandeVerrouillee)
                    .creneauId(creneau.getId())
                    .patientId(demandeVerrouillee.getPatientId())
                    .professionnelId(creneau.getProfessionnelId())
                    .dateDebutCreneau(creneau.getDateDebut())
                    .dateFinCreneau(creneau.getDateFin())
                    .dateProposition(maintenant)
                    .dateExpiration(expiration)
                    .statut(StatutDemandeAttente.PROPOSE)
                    .build());

            demandeVerrouillee.setStatut(StatutDemandeAttente.PROPOSE);
            demandeVerrouillee.setCreneauProposeId(creneau.getId());
            demandeVerrouillee.setPropositionActiveId(prop.getId());
            demandeVerrouillee.setDateExpirationProposition(expiration);
            demandeAttenteRepository.saveAndFlush(demandeVerrouillee);

            creneau.reserverTemporairement(demandeVerrouillee.getId(), prop.getId(), expiration);
            creneauRepository.saveAndFlush(creneau);

            String message = String.format(
                    "Un créneau correspondant à vos disponibilités est disponible avec %s le %s à %s. Vous avez %d minutes pour accepter cette proposition.",
                    creneau.getProfessionnelId(),
                    creneau.getDateDebut().format(FORMAT_DATE_FR),
                    creneau.getDateDebut().format(FORMAT_HEURE_FR),
                    proposalExpirationMinutes
            );

            enregistrerEtDiffuserNotification(
                    demandeVerrouillee.getPatientId(),
                    demandeVerrouillee.getId(),
                    prop.getId(),
                    creneau.getId(),
                    "PROPOSITION",
                    "Nouveau créneau disponible !",
                    message,
                    expiration
            );

            eventPublisher.publierWaitlistProposed(new WaitlistSlotProposedEvent(
                    demandeVerrouillee.getId(),
                    prop.getId(),
                    creneau.getId(),
                    demandeVerrouillee.getPatientId(),
                    creneau.getProfessionnelId(),
                    creneau.getTypeProfessionnel().name(),
                    creneau.getDateDebut(),
                    creneau.getDateFin(),
                    expiration,
                    message
            ));

            log.info("Créneau #{} proposé à patient={} (demande #{}, expire à {})",
                    creneau.getId(), demandeVerrouillee.getPatientId(), demandeVerrouillee.getId(), expiration);
            return;
        }
    }

    @Override
    @Transactional
    public void rechercherPourProfessionnel(String professionnelId) {
        LocalDateTime maintenant = LocalDateTime.now();
        List<Creneau> creneaux = creneauRepository.findByProfessionnelId(professionnelId);
        creneaux.stream()
                .filter(c -> c.getDateDebut().isAfter(maintenant) && c.estLibre())
                .sorted(Comparator.comparing(Creneau::getDateDebut))
                .forEach(c -> rechercherEtProposerPourCreneau(c.getId()));
    }

    @Override
    @Transactional
    public void libererSiReservationExpiree(Long creneauId) {
        creneauRepository.findByIdForUpdate(creneauId).ifPresent(c -> libererSiReservationExpireeInterne(c, LocalDateTime.now()));
    }

    @Override
    @Transactional
    public int expirerPropositionsEchues() {
        LocalDateTime maintenant = LocalDateTime.now();
        List<PropositionAttente> echues = propositionAttenteRepository
                .findByStatutAndDateExpirationBefore(StatutDemandeAttente.PROPOSE, maintenant);

        int nbExpirees = 0;
        for (PropositionAttente candidate : echues) {
            PropositionAttente prop = propositionAttenteRepository.findByIdForUpdate(candidate.getId()).orElse(null);
            if (prop == null || prop.getStatut() != StatutDemandeAttente.PROPOSE || !prop.getDateExpiration().isBefore(maintenant)) {
                continue;
            }

            prop.setStatut(StatutDemandeAttente.EXPIREE);
            prop.setDateReponse(maintenant);
            propositionAttenteRepository.saveAndFlush(prop);

            DemandeAttente demande = demandeAttenteRepository.findByIdForUpdate(prop.getDemandeAttente().getId()).orElse(null);
            if (demande != null && demande.getStatut() == StatutDemandeAttente.PROPOSE
                    && prop.getId().equals(demande.getPropositionActiveId())) {
                boolean periodeDepassee = demande.getDateFinSouhaitee().isBefore(maintenant.toLocalDate());
                demande.setStatut(periodeDepassee ? StatutDemandeAttente.EXPIREE : StatutDemandeAttente.EN_ATTENTE);
                demande.setCreneauProposeId(null);
                demande.setPropositionActiveId(null);
                demande.setDateExpirationProposition(null);
                demandeAttenteRepository.saveAndFlush(demande);
            }

            Creneau creneau = creneauRepository.findByIdForUpdate(prop.getCreneauId()).orElse(null);
            if (creneau != null && prop.getId().equals(creneau.getPropositionReserveeId())) {
                creneau.libererReservationTemporaire();
                creneauRepository.saveAndFlush(creneau);
            }

            enregistrerEtDiffuserNotification(
                    prop.getPatientId(),
                    prop.getDemandeAttente().getId(),
                    prop.getId(),
                    prop.getCreneauId(),
                    "EXPIRATION",
                    "Proposition expirée",
                    String.format("La proposition pour le %s à %s a expiré faute de réponse.",
                            prop.getDateDebutCreneau().format(FORMAT_DATE_FR),
                            prop.getDateDebutCreneau().format(FORMAT_HEURE_FR)),
                    null
            );

            eventPublisher.publierWaitlistExpired(new WaitlistSlotExpiredEvent(
                    prop.getDemandeAttente().getId(),
                    prop.getId(),
                    prop.getCreneauId(),
                    prop.getPatientId(),
                    prop.getProfessionnelId(),
                    prop.getDateExpiration()
            ));

            nbExpirees++;
            if (creneau != null) {
                rechercherEtProposerPourCreneau(creneau.getId());
            }
        }

        // Clôturer les demandes EN_ATTENTE dont la période souhaitée est terminée
        List<DemandeAttente> demandesPassees = demandeAttenteRepository
                .findByStatutAndDateFinSouhaiteeBefore(StatutDemandeAttente.EN_ATTENTE, maintenant.toLocalDate());
        for (DemandeAttente d : demandesPassees) {
            d.setStatut(StatutDemandeAttente.EXPIREE);
            demandeAttenteRepository.save(d);
        }

        return nbExpirees;
    }

    @Override
    @Transactional
    public void marquerDemandeTermineePourRendezVous(Long rendezVousId) {
        if (rendezVousId == null) return;
        demandeAttenteRepository.findByRendezVousConfirmeId(rendezVousId).ifPresent(demande -> {
            if (demande.getStatut() == StatutDemandeAttente.ACCEPTEE) {
                demande.setStatut(StatutDemandeAttente.TERMINEE);
                demandeAttenteRepository.save(demande);
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationAttenteResponse> getNotificationsPatient(String patientId) {
        return notificationAttenteRepository.findByPatientIdOrderByDateCreationDescIdDesc(patientId)
                .stream()
                .map(this::mapNotificationToResponse)
                .toList();
    }

    @Override
    @Transactional
    public NotificationAttenteResponse marquerNotificationLue(Long notificationId, String patientId) {
        NotificationAttente notif = notificationAttenteRepository.findByIdAndPatientId(notificationId, patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification introuvable"));
        notif.setLue(true);
        return mapNotificationToResponse(notificationAttenteRepository.save(notif));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CreneauIndisponibleResponse> getCreneauxIndisponibles(
            String professionnelId, LocalDate dateDebut, LocalDate dateFin) {

        LocalDate aujourdhui = LocalDate.now();
        LocalDate debut = (dateDebut == null || dateDebut.isBefore(aujourdhui)) ? aujourdhui : dateDebut;
        LocalDate fin = (dateFin == null || dateFin.isBefore(debut)) ? debut.plusDays(14) : dateFin;
        if (fin.isAfter(debut.plusDays(31))) {
            fin = debut.plusDays(31);
        }

        DisponibilitesResponse dispo = chargerDisponibilitesSansBloquer(professionnelId);
        TypeProfessionnel type = determinerType(professionnelId, dispo);
        LocalTime hDebut = (dispo != null && dispo.getHeureDebut() != null)
                ? dispo.getHeureDebut()
                : (type == TypeProfessionnel.LABORANTIN ? LocalTime.of(7, 0) : LocalTime.of(8, 0));
        LocalTime hFin = (dispo != null && dispo.getHeureFin() != null)
                ? dispo.getHeureFin()
                : (type == TypeProfessionnel.LABORANTIN ? LocalTime.of(13, 0) : LocalTime.of(16, 0));
        Set<DayOfWeek> joursTravail = extraireJoursTravail(dispo, type);

        List<Creneau> existants = creneauRepository.findByProfessionnelId(professionnelId);
        Map<LocalDateTime, Creneau> parDebut = new HashMap<>();
        for (Creneau c : existants) {
            parDebut.put(c.getDateDebut(), c);
        }

        LocalDateTime maintenant = LocalDateTime.now();
        List<CreneauIndisponibleResponse> resultat = new ArrayList<>();
        Set<LocalDateTime> vus = new HashSet<>();

        for (LocalDate d = debut; !d.isAfter(fin); d = d.plusDays(1)) {
            if (!joursTravail.contains(d.getDayOfWeek())) {
                continue;
            }
            LocalTime curseur = hDebut;
            while (!curseur.plusMinutes(30).isAfter(hFin)) {
                LocalDateTime slotDebut = LocalDateTime.of(d, curseur);
                LocalDateTime slotFin = slotDebut.plusMinutes(30);
                curseur = curseur.plusMinutes(30);

                if (!slotDebut.isAfter(maintenant)
                        || estPendantPauseDejeuner(slotDebut, slotFin)
                        || indisponibiliteRepository.existsChevauchementActif(professionnelId, slotDebut, slotFin, null)) {
                    continue;
                }

                Creneau existant = parDebut.get(slotDebut);
                if (existant != null && existant.estLibre()) {
                    // Déjà disponible pour une réservation classique : ne jamais afficher ici
                    continue;
                }

                vus.add(slotDebut);
                resultat.add(CreneauIndisponibleResponse.builder()
                        .professionnelId(professionnelId)
                        .typeProfessionnel(existant != null ? existant.getTypeProfessionnel() : type)
                        .date(d)
                        .dateDebut(slotDebut)
                        .dateFin(slotFin)
                        .raison(existant != null ? "OCCUPE" : "NON_OUVERT")
                        .build());
            }
        }

        // Inclure aussi d'éventuels créneaux occupés créés manuellement hors plage standard
        for (Creneau c : existants) {
            if (c.estLibre() || !c.getDateDebut().isAfter(maintenant)
                    || estPendantPauseDejeuner(c.getDateDebut(), c.getDateFin())
                    || vus.contains(c.getDateDebut())) {
                continue;
            }
            LocalDate jour = c.getDateDebut().toLocalDate();
            if (!jour.isBefore(debut) && !jour.isAfter(fin)) {
                resultat.add(CreneauIndisponibleResponse.builder()
                        .professionnelId(professionnelId)
                        .typeProfessionnel(c.getTypeProfessionnel())
                        .date(jour)
                        .dateDebut(c.getDateDebut())
                        .dateFin(c.getDateFin())
                        .raison("OCCUPE")
                        .build());
            }
        }

        resultat.sort(Comparator.comparing(CreneauIndisponibleResponse::getDateDebut));
        return resultat;
    }

    private static boolean estPendantPauseDejeuner(LocalDateTime debut, LocalDateTime fin) {
        if (debut == null || fin == null) return false;
        return debut.toLocalTime().isBefore(PAUSE_DEJEUNER_FIN)
                && fin.toLocalTime().isAfter(PAUSE_DEJEUNER_DEBUT);
    }

    private DisponibilitesResponse chargerDisponibilitesSansBloquer(String professionnelId) {
        try {
            return userClient.getDisponibilites(professionnelId);
        } catch (RuntimeException e) {
            log.debug("Disponibilités par défaut utilisées pour {} ({})", professionnelId, e.getMessage());
            return null;
        }
    }

    private TypeProfessionnel determinerType(String professionnelId, DisponibilitesResponse dispo) {
        if (dispo != null && dispo.getTypeProfessionnel() != null
                && dispo.getTypeProfessionnel().toUpperCase().contains("LABO")) {
            return TypeProfessionnel.LABORANTIN;
        }
        return professionnelId.toLowerCase().contains("labo") ? TypeProfessionnel.LABORANTIN : TypeProfessionnel.MEDECIN;
    }

    private Set<DayOfWeek> extraireJoursTravail(DisponibilitesResponse dispo, TypeProfessionnel type) {
        Set<DayOfWeek> jours = new HashSet<>();
        if (dispo != null && dispo.getJoursTravail() != null && !dispo.getJoursTravail().isEmpty()) {
            for (String j : dispo.getJoursTravail()) {
                try {
                    jours.add(DayOfWeek.valueOf(j.trim().toUpperCase()));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        if (jours.isEmpty()) {
            jours.addAll(List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY, DayOfWeek.FRIDAY));
            if (type == TypeProfessionnel.LABORANTIN) {
                jours.add(DayOfWeek.SATURDAY);
            }
        }
        return jours;
    }

    // ------------------------------------------------------------------ Helpers privés

    private void libererSiReservationExpireeInterne(Creneau creneau, LocalDateTime maintenant) {
        if (creneau.getDemandeAttenteReserveeId() != null
                && creneau.getReservationTemporaireExpireA() != null
                && !creneau.getReservationTemporaireExpireA().isAfter(maintenant)) {

            Long propId = creneau.getPropositionReserveeId();
            Long demandeId = creneau.getDemandeAttenteReserveeId();
            creneau.libererReservationTemporaire();
            creneauRepository.saveAndFlush(creneau);

            if (propId != null) {
                propositionAttenteRepository.findByIdForUpdate(propId).ifPresent(prop -> {
                    if (prop.getStatut() == StatutDemandeAttente.PROPOSE) {
                        prop.setStatut(StatutDemandeAttente.EXPIREE);
                        prop.setDateReponse(maintenant);
                        propositionAttenteRepository.saveAndFlush(prop);
                        eventPublisher.publierWaitlistExpired(new WaitlistSlotExpiredEvent(
                                demandeId, prop.getId(), creneau.getId(),
                                prop.getPatientId(), prop.getProfessionnelId(), prop.getDateExpiration()
                        ));
                    }
                });
            }
            if (demandeId != null) {
                demandeAttenteRepository.findByIdForUpdate(demandeId).ifPresent(d -> {
                    if (d.getStatut() == StatutDemandeAttente.PROPOSE) {
                        d.setStatut(d.getDateFinSouhaitee().isBefore(maintenant.toLocalDate())
                                ? StatutDemandeAttente.EXPIREE
                                : StatutDemandeAttente.EN_ATTENTE);
                        d.setCreneauProposeId(null);
                        d.setPropositionActiveId(null);
                        d.setDateExpirationProposition(null);
                        demandeAttenteRepository.saveAndFlush(d);
                    }
                });
            }
        }
    }

    private boolean estCompatible(DemandeAttente demande, Creneau creneau, LocalDateTime maintenant) {
        if (demande.getTypeProfessionnel() != creneau.getTypeProfessionnel()) {
            return false;
        }
        LocalDate jourCreneau = creneau.getDateDebut().toLocalDate();
        if (jourCreneau.isBefore(demande.getDateDebutSouhaitee())
                || jourCreneau.isAfter(demande.getDateFinSouhaitee())
                || jourCreneau.isBefore(maintenant.toLocalDate())) {
            return false;
        }
        if (demande.getJoursPreferes() != null && !demande.getJoursPreferes().isEmpty()
                && !demande.getJoursPreferes().contains(creneau.getDateDebut().getDayOfWeek())) {
            return false;
        }

        LocalTime debutCreneau = creneau.getDateDebut().toLocalTime();
        LocalTime finCreneau = creneau.getDateFin().toLocalTime();
        if (estPendantPauseDejeuner(creneau.getDateDebut(), creneau.getDateFin())
                || creneau.estBloque()
                || indisponibiliteRepository.existsChevauchementActif(
                        creneau.getProfessionnelId(), creneau.getDateDebut(), creneau.getDateFin(), null)) {
            return false;
        }
        if (debutCreneau.isBefore(demande.getHeureDebut()) || finCreneau.isAfter(demande.getHeureFin())) {
            return false;
        }

        if (demande.getPreferenceMoment() == PreferenceMoment.MATIN && !debutCreneau.isBefore(SEUIL_APRES_MIDI)) {
            return false;
        }
        if (demande.getPreferenceMoment() == PreferenceMoment.APRES_MIDI && debutCreneau.isBefore(SEUIL_APRES_MIDI)) {
            return false;
        }

        if (propositionAttenteRepository.existsByDemandeAttenteIdAndCreneauIdAndStatutIn(
                demande.getId(), creneau.getId(), STATUTS_CRENEAU_EXCLU)) {
            return false;
        }

        if (rendezVousRepository.existsChevauchementPatient(
                demande.getPatientId(), StatutRdv.CONFIRME, creneau.getDateDebut(), creneau.getDateFin())) {
            return false;
        }

        if (creneau.getTypeProfessionnel() == TypeProfessionnel.LABORANTIN && demande.getAnalyseId() != null) {
            try {
                AnalyseResponse analyse = analyseClient.getAnalyseById(demande.getAnalyseId());
                if (analyse == null || !"EN_ATTENTE".equalsIgnoreCase(analyse.getStatut())) {
                    return false;
                }
            } catch (RuntimeException e) {
                log.warn("Analyse #{} non vérifiable lors du matching waitlist : {}", demande.getAnalyseId(), e.getMessage());
                return false;
            }
        }
        return true;
    }

    private void validerPreferences(DemandeAttenteRequest request, Long ignorerDemandeId) {
        if (request.getDateFinSouhaitee().isBefore(request.getDateDebutSouhaitee())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La date de fin souhaitée doit être postérieure ou égale à la date de début");
        }
        if (request.getDateFinSouhaitee().isBefore(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La période souhaitée ne peut pas être entièrement dans le passé");
        }
        if (!request.getHeureFin().isAfter(request.getHeureDebut())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'heure de fin doit être postérieure à l'heure de début");
        }
        if (!request.getHeureDebut().isBefore(PAUSE_DEJEUNER_DEBUT) && !request.getHeureFin().isAfter(PAUSE_DEJEUNER_FIN)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Les horaires entre 12h00 et 14h00 correspondent à la pause des professionnels");
        }

        if (request.getTypeProfessionnel() == TypeProfessionnel.LABORANTIN) {
            validerAnalysePourPatient(request.getAnalyseId(), request.getPatientId());
        }

        Set<DayOfWeek> joursNouveaux = normaliserJours(request.getJoursPreferes());
        List<DemandeAttente> existantes = demandeAttenteRepository
                .findByPatientIdAndProfessionnelIdAndStatutIn(
                        request.getPatientId(), request.getProfessionnelId(), STATUTS_DEMANDE_ACTIFS);

        for (DemandeAttente d : existantes) {
            if (ignorerDemandeId != null && ignorerDemandeId.equals(d.getId())) {
                continue;
            }
            boolean datesChevauchent = !d.getDateDebutSouhaitee().isAfter(request.getDateFinSouhaitee())
                    && !d.getDateFinSouhaitee().isBefore(request.getDateDebutSouhaitee());
            boolean heuresChevauchent = d.getHeureDebut().isBefore(request.getHeureFin())
                    && d.getHeureFin().isAfter(request.getHeureDebut());
            boolean joursChevauchent = joursNouveaux.isEmpty() || d.getJoursPreferes().isEmpty()
                    || d.getJoursPreferes().stream().anyMatch(joursNouveaux::contains);

            if (datesChevauchent && heuresChevauchent && joursChevauchent) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Vous avez déjà une demande active sur cette période et ces horaires pour ce professionnel");
            }
        }
    }

    private Long validerAnalysePourPatient(Long analyseId, String patientId) {
        if (analyseId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'analyseId est obligatoire pour rejoindre la liste d'attente d'un laboratoire");
        }
        AnalyseResponse analyse = analyseClient.getAnalyseById(analyseId);
        if (analyse == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La prescription d'analyse n'existe pas");
        }
        if (analyse.getPatientId() != null && !analyse.getPatientId().equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Cette prescription d'analyse n'appartient pas au patient");
        }
        if (analyse.getStatut() != null && !"EN_ATTENTE".equalsIgnoreCase(analyse.getStatut())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'analyse n'est plus au statut EN_ATTENTE");
        }
        return analyseId;
    }

    private Set<DayOfWeek> normaliserJours(Set<DayOfWeek> jours) {
        return jours == null ? new HashSet<>() : new HashSet<>(jours);
    }

    private void verifierProprietaireOuAdmin(DemandeAttente demande, String actorId, String actorRole) {
        if ("ADMIN".equalsIgnoreCase(actorRole)) {
            return;
        }
        if (actorId != null && !actorId.equalsIgnoreCase(demande.getPatientId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Accès refusé : vous ne pouvez gérer que vos propres demandes d'attente");
        }
    }

    private void enregistrerEtDiffuserNotification(
            String patientId, Long demandeId, Long propId, Long creneauId,
            String type, String titre, String message, LocalDateTime dateExpiration) {

        NotificationAttente notif = notificationAttenteRepository.save(NotificationAttente.builder()
                .patientId(patientId)
                .demandeAttenteId(demandeId)
                .propositionId(propId)
                .creneauId(creneauId)
                .type(type)
                .titre(titre)
                .message(message)
                .dateCreation(LocalDateTime.now())
                .dateExpiration(dateExpiration)
                .lue(false)
                .build());

        NotificationAttenteResponse dto = mapNotificationToResponse(notif);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notificationStreamService.diffuser(dto);
                }
            });
        } else {
            notificationStreamService.diffuser(dto);
        }
    }

    private DemandeAttenteResponse mapToResponse(DemandeAttente d) {
        List<PropositionAttenteResponse> props = propositionAttenteRepository
                .findByDemandeAttenteIdOrderByDatePropositionDescIdDesc(d.getId())
                .stream()
                .map(this::mapPropositionToResponse)
                .toList();

        PropositionAttenteResponse active = props.stream()
                .filter(p -> p.getStatut() == StatutDemandeAttente.PROPOSE)
                .findFirst()
                .orElse(null);

        return DemandeAttenteResponse.builder()
                .id(d.getId())
                .patientId(d.getPatientId())
                .professionnelId(d.getProfessionnelId())
                .typeProfessionnel(d.getTypeProfessionnel())
                .dateDebutSouhaitee(d.getDateDebutSouhaitee())
                .dateFinSouhaitee(d.getDateFinSouhaitee())
                .joursPreferes(d.getJoursPreferes())
                .heureDebut(d.getHeureDebut())
                .heureFin(d.getHeureFin())
                .preferenceMoment(d.getPreferenceMoment())
                .motif(d.getMotif())
                .description(d.getDescription())
                .analyseId(d.getAnalyseId())
                .dateInscription(d.getDateInscription())
                .statut(d.getStatut())
                .creneauProposeId(d.getCreneauProposeId())
                .propositionActiveId(d.getPropositionActiveId())
                .dateExpirationProposition(d.getDateExpirationProposition())
                .rendezVousConfirmeId(d.getRendezVousConfirmeId())
                .propositionActive(active)
                .propositions(props)
                .build();
    }

    private PropositionAttenteResponse mapPropositionToResponse(PropositionAttente p) {
        return PropositionAttenteResponse.builder()
                .id(p.getId())
                .demandeAttenteId(p.getDemandeAttente().getId())
                .creneauId(p.getCreneauId())
                .patientId(p.getPatientId())
                .professionnelId(p.getProfessionnelId())
                .dateDebutCreneau(p.getDateDebutCreneau())
                .dateFinCreneau(p.getDateFinCreneau())
                .dateProposition(p.getDateProposition())
                .dateExpiration(p.getDateExpiration())
                .dateReponse(p.getDateReponse())
                .statut(p.getStatut())
                .build();
    }

    private NotificationAttenteResponse mapNotificationToResponse(NotificationAttente n) {
        return NotificationAttenteResponse.builder()
                .id(n.getId())
                .patientId(n.getPatientId())
                .demandeAttenteId(n.getDemandeAttenteId())
                .propositionId(n.getPropositionId())
                .creneauId(n.getCreneauId())
                .type(n.getType())
                .titre(n.getTitre())
                .message(n.getMessage())
                .dateCreation(n.getDateCreation())
                .dateExpiration(n.getDateExpiration())
                .lue(n.isLue())
                .build();
    }

    private RendezVousResponse mapToRendezVousResponse(RendezVous rdv) {
        Creneau c = rdv.getCreneau();
        return RendezVousResponse.builder()
                .id(rdv.getId())
                .patientId(rdv.getPatientId())
                .motif(rdv.getMotif())
                .description(rdv.getDescription())
                .statut(rdv.getStatut())
                .analyseId(rdv.getAnalyseId())
                .creneauId(c != null ? c.getId() : null)
                .professionnelId(c != null ? c.getProfessionnelId() : null)
                .typeProfessionnel(c != null ? c.getTypeProfessionnel() : null)
                .dateDebut(c != null ? c.getDateDebut() : null)
                .dateFin(c != null ? c.getDateFin() : null)
                .indisponibiliteId(rdv.getIndisponibiliteId())
                .reprogrammeDepuisId(rdv.getReprogrammeDepuisId())
                .nouveauRendezVousId(rdv.getNouveauRendezVousId())
                .reprogrammationRefusee(rdv.isReprogrammationRefusee())
                .dateReprogrammation(rdv.getDateReprogrammation())
                .build();
    }
}
