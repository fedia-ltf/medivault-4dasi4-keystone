package tn.esprit.medivault.rendezvous.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.medivault.rendezvous.client.AnalyseClient;
import tn.esprit.medivault.rendezvous.client.UserClient;
import tn.esprit.medivault.rendezvous.dto.*;
import tn.esprit.medivault.rendezvous.entity.Creneau;
import tn.esprit.medivault.rendezvous.entity.NotificationAttente;
import tn.esprit.medivault.rendezvous.entity.RendezVous;
import tn.esprit.medivault.rendezvous.enums.StatutRdv;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;
import tn.esprit.medivault.rendezvous.event.RendezVousAnnuleEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousConfirmeEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousReprogrammationRefuseeEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousReprogrammeEvent;
import tn.esprit.medivault.rendezvous.messaging.RendezvousEventPublisher;
import tn.esprit.medivault.rendezvous.repository.CreneauRepository;
import tn.esprit.medivault.rendezvous.repository.IndisponibiliteRepository;
import tn.esprit.medivault.rendezvous.repository.NotificationAttenteRepository;
import tn.esprit.medivault.rendezvous.repository.RendezVousRepository;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class RendezvousServiceImpl implements IRendezvousService {

    private static final LocalTime PAUSE_DEJEUNER_DEBUT = LocalTime.of(12, 0);
    private static final LocalTime PAUSE_DEJEUNER_FIN = LocalTime.of(14, 0);

    private final CreneauRepository creneauRepository;
    private final RendezVousRepository rendezVousRepository;
    private final IndisponibiliteRepository indisponibiliteRepository;
    private final NotificationAttenteRepository notificationAttenteRepository;
    private final UserClient userClient;
    private final AnalyseClient analyseClient;
    private final RendezvousEventPublisher eventPublisher;
    private final IWaitlistService waitlistService;

    @Override
    @Transactional
    public List<CreneauResponse> genererCreneaux(String professionnelId) {
        log.info("Appel synchrone OpenFeign vers user-service pour le professionnel {}", professionnelId);
        DisponibilitesResponse dispo = userClient.getDisponibilites(professionnelId);
        if (dispo == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Professionnel introuvable");
        }

        TypeProfessionnel type = TypeProfessionnel.MEDECIN;
        if (dispo.getTypeProfessionnel() != null) {
            String tp = dispo.getTypeProfessionnel().toUpperCase();
            if (tp.contains("LABO")) {
                type = TypeProfessionnel.LABORANTIN;
            } else {
                type = TypeProfessionnel.MEDECIN;
            }
        }

        LocalTime heureDebut = dispo.getHeureDebut() != null ? dispo.getHeureDebut() : LocalTime.of(9, 0);
        LocalTime heureFin = dispo.getHeureFin() != null ? dispo.getHeureFin() : LocalTime.of(17, 0);
        List<String> jours = dispo.getJoursTravail() != null ? dispo.getJoursTravail() : List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY");

        List<Creneau> nouveauxCreneaux = new ArrayList<>();
        LocalDate today = LocalDate.now();

        // Générer les créneaux pour les 7 prochains jours
        for (int i = 1; i <= 7; i++) {
            LocalDate date = today.plusDays(i);
            DayOfWeek dow = date.getDayOfWeek();
            if (jours.stream().anyMatch(j -> j.equalsIgnoreCase(dow.name()))) {
                LocalTime current = heureDebut;
                while (current.isBefore(heureFin)) {
                    LocalDateTime start = LocalDateTime.of(date, current);
                    LocalDateTime end = start.plusMinutes(30);
                    if (!estPendantPauseDejeuner(start, end)
                            && !indisponibiliteRepository.existsChevauchementActif(professionnelId, start, end, null)
                            && !creneauRepository.existsByProfessionnelIdAndDateDebutAndDateFin(professionnelId, start, end)) {
                        nouveauxCreneaux.add(Creneau.builder()
                                .professionnelId(professionnelId)
                                .typeProfessionnel(type)
                                .dateDebut(start)
                                .dateFin(end)
                                .build());
                    }
                    current = current.plusMinutes(30);
                }
            }
        }

        List<Creneau> saved = creneauRepository.saveAllAndFlush(nouveauxCreneaux);
        log.info("{} créneaux générés pour le professionnel {}", saved.size(), professionnelId);
        saved.forEach(c -> waitlistService.rechercherEtProposerPourCreneau(c.getId()));
        return saved.stream().map(this::mapToCreneauResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CreneauResponse> getCreneauxLibres(String professionnelId, LocalDate date) {
        List<Creneau> creneaux;
        if (date != null) {
            LocalDateTime start = date.atStartOfDay();
            LocalDateTime end = date.plusDays(1).atStartOfDay();
            creneaux = creneauRepository.findByProfessionnelIdAndDate(professionnelId, start, end);
        } else {
            creneaux = creneauRepository.findByProfessionnelId(professionnelId);
        }

        return creneaux.stream()
                .filter(Creneau::estLibre)
                .filter(c -> !estPendantPauseDejeuner(c.getDateDebut(), c.getDateFin()))
                .filter(c -> !indisponibiliteRepository.existsChevauchementActif(
                        c.getProfessionnelId(), c.getDateDebut(), c.getDateFin(), null))
                .map(this::mapToCreneauResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CreneauResponse> getTousCreneauxProfessionnel(String professionnelId) {
        return creneauRepository.findByProfessionnelId(professionnelId).stream()
                .sorted(java.util.Comparator.comparing(Creneau::getDateDebut))
                .map(this::mapToCreneauResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public RendezVousResponse prendreRendezVous(RendezVousRequest request) {
        Creneau creneau = creneauRepository.findByIdForUpdate(request.getCreneauId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Créneau introuvable"));

        if (estPendantPauseDejeuner(creneau.getDateDebut(), creneau.getDateFin())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Impossible de réserver entre 12h00 et 14h00 (pause des professionnels)");
        }

        if (creneau.estBloque() || indisponibiliteRepository.existsChevauchementActif(
                creneau.getProfessionnelId(), creneau.getDateDebut(), creneau.getDateFin(), null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce créneau est bloqué par une indisponibilité du professionnel");
        }

        waitlistService.libererSiReservationExpiree(creneau.getId());

        if (creneau.estReserveTemporairement(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce créneau est temporairement réservé pour un patient de la liste d'attente");
        }

        // RG8 : Vérification de la disponibilité du créneau
        if (!creneau.estLibre()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce créneau est déjà réservé");
        }

        Long analyseId = null;

        // Contrôles spécifiques pour un rendez-vous au laboratoire (Page 15)
        if (creneau.getTypeProfessionnel() == TypeProfessionnel.LABORANTIN) {
            if (request.getAnalyseId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "L'analyseId est obligatoire pour réserver un rendez-vous au laboratoire");
            }

            // Appel synchrone OpenFeign vers analyse-service (GET /analyses/{id})
            AnalyseResponse analyse = analyseClient.getAnalyseById(request.getAnalyseId());
            if (analyse == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La prescription d'analyse n'existe pas");
            }

            // Contrôle 2 : Propriétaire de l'analyse
            if (analyse.getPatientId() != null && !analyse.getPatientId().equals(request.getPatientId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "L'analyse n'appartient pas au patient qui effectue la réservation");
            }

            // Contrôle 3 : Statut de l'analyse (doit être EN_ATTENTE)
            if (analyse.getStatut() != null && !"EN_ATTENTE".equalsIgnoreCase(analyse.getStatut())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "L'analyse n'est pas au statut EN_ATTENTE");
            }

            analyseId = request.getAnalyseId();
        }

        // Un seul rendez-vous par créneau (creneau_id unique) : si le créneau avait un rendez-vous ANNULE,
        // on réutilise cette ligne pour la nouvelle réservation au lieu d'en insérer une seconde.
        RendezVous rdv = creneau.getRendezVous();
        if (rdv == null) {
            rdv = RendezVous.builder().creneau(creneau).build();
            creneau.setRendezVous(rdv);
        }
        rdv.setPatientId(request.getPatientId());
        rdv.setMotif(request.getMotif());
        rdv.setDescription(request.getDescription());
        rdv.setStatut(StatutRdv.CONFIRME);
        rdv.setAnalyseId(analyseId);
        RendezVous saved = rendezVousRepository.save(rdv);

        // Publication de l'événement RendezVousConfirme (dossier, analyse, notification)
        RendezVousConfirmeEvent event = new RendezVousConfirmeEvent(
                saved.getId(),
                saved.getPatientId(),
                creneau.getProfessionnelId(),
                creneau.getTypeProfessionnel().name(),
                saved.getAnalyseId(),
                creneau.getDateDebut()
        );
        eventPublisher.publierRendezVousConfirme(event);

        return mapToRendezVousResponse(saved);
    }

    @Override
    @Transactional
    public RendezVousResponse annulerRendezVous(Long id) {
        RendezVous rdv = rendezVousRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rendez-vous introuvable"));

        if (rdv.getStatut() == StatutRdv.ANNULE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Le rendez-vous est déjà annulé");
        }

        rdv.annuler();
        RendezVous saved = rendezVousRepository.saveAndFlush(rdv);
        Creneau creneau = saved.getCreneau();

        // Publication de l'événement RendezVousAnnule (repasse l'analyse EN_ATTENTE, accès RETIRE)
        RendezVousAnnuleEvent annuleEvent = new RendezVousAnnuleEvent(
                saved.getId(),
                saved.getPatientId(),
                creneau != null ? creneau.getProfessionnelId() : null,
                creneau != null ? creneau.getTypeProfessionnel().name() : null,
                saved.getAnalyseId()
        );
        eventPublisher.publierRendezVousAnnule(annuleEvent);

        log.info("Rendez-vous {} annulé et événement RendezVousAnnule publié", id);
        if (creneau != null && creneau.getDateDebut().isAfter(LocalDateTime.now())) {
            waitlistService.rechercherEtProposerPourCreneau(creneau.getId());
        }
        return mapToRendezVousResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public CreneauResponse getCreneauById(Long id) {
        Creneau creneau = creneauRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Créneau introuvable"));
        return mapToCreneauResponse(creneau);
    }

    @Override
    @Transactional
    public CreneauResponse creerCreneau(CreneauRequest request) {
        if (request.getDateFin().isBefore(request.getDateDebut())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La date de fin doit être postérieure à la date de début");
        }
        if (estPendantPauseDejeuner(request.getDateDebut(), request.getDateFin())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Les créneaux entre 12h00 et 14h00 ne sont pas disponibles (pause des professionnels)");
        }
        if (indisponibiliteRepository.existsChevauchementActif(
                request.getProfessionnelId(), request.getDateDebut(), request.getDateFin(), null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de créer un créneau sur une période bloquée par une indisponibilité");
        }
        Creneau c = Creneau.builder()
                .professionnelId(request.getProfessionnelId())
                .typeProfessionnel(request.getTypeProfessionnel() != null ? request.getTypeProfessionnel() : TypeProfessionnel.MEDECIN)
                .dateDebut(request.getDateDebut())
                .dateFin(request.getDateFin())
                .build();
        Creneau saved = creneauRepository.saveAndFlush(c);
        log.info("Créneau {} créé manuellement pour le professionnel {}", saved.getId(), saved.getProfessionnelId());
        waitlistService.rechercherEtProposerPourCreneau(saved.getId());
        return mapToCreneauResponse(saved);
    }

    @Override
    @Transactional
    public CreneauResponse modifierCreneau(Long id, CreneauRequest request) {
        Creneau c = creneauRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Créneau introuvable"));
        if (!c.estLibre()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Impossible de modifier un créneau déjà réservé ou proposé");
        }
        LocalDateTime nouveauDebut = request.getDateDebut() != null ? request.getDateDebut() : c.getDateDebut();
        LocalDateTime nouveauFin = request.getDateFin() != null ? request.getDateFin() : c.getDateFin();
        if (estPendantPauseDejeuner(nouveauDebut, nouveauFin)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Les créneaux entre 12h00 et 14h00 ne sont pas disponibles (pause des professionnels)");
        }
        if (indisponibiliteRepository.existsChevauchementActif(
                c.getProfessionnelId(), nouveauDebut, nouveauFin, null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de déplacer un créneau sur une période bloquée par une indisponibilité");
        }
        if (request.getDateDebut() != null) c.setDateDebut(request.getDateDebut());
        if (request.getDateFin() != null) c.setDateFin(request.getDateFin());
        Creneau updated = creneauRepository.saveAndFlush(c);
        log.info("Créneau {} modifié avec succès", id);
        waitlistService.rechercherEtProposerPourCreneau(updated.getId());
        return mapToCreneauResponse(updated);
    }

    private static boolean estPendantPauseDejeuner(LocalDateTime debut, LocalDateTime fin) {
        if (debut == null || fin == null) return false;
        return debut.toLocalTime().isBefore(PAUSE_DEJEUNER_FIN)
                && fin.toLocalTime().isAfter(PAUSE_DEJEUNER_DEBUT);
    }

    @Override
    @Transactional
    public void supprimerCreneau(Long id) {
        Creneau creneau = creneauRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Créneau introuvable"));
        if (!creneau.estLibre()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Impossible de supprimer un créneau déjà réservé ou proposé");
        }
        creneauRepository.delete(creneau);
        log.info("Créneau {} supprimé avec succès", id);
    }

    @Override
    @Transactional(readOnly = true)
    public RendezVousResponse getRendezVousById(Long id) {
        RendezVous rdv = rendezVousRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rendez-vous introuvable"));
        return mapToRendezVousResponse(rdv);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RendezVousResponse> getAllRendezVous() {
        return rendezVousRepository.findAll().stream()
                .map(this::mapToRendezVousResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<RendezVousResponse> getRendezVousByPatient(String patientId) {
        return rendezVousRepository.findByPatientIdOrderByCreneauDateDebutDesc(patientId).stream()
                .map(this::mapToRendezVousResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<RendezVousResponse> getRendezVousByProfessionnel(String professionnelId) {
        return rendezVousRepository.findByCreneauProfessionnelIdOrderByCreneauDateDebutDesc(professionnelId).stream()
                .map(this::mapToRendezVousResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void supprimerRendezVous(Long id) {
        RendezVous rdv = rendezVousRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rendez-vous introuvable"));

        Creneau creneau = rdv.getCreneau();
        if (creneau != null) {
            creneau.setRendezVous(null);
            creneauRepository.save(creneau);
        }

        rendezVousRepository.delete(rdv);
        log.info("Rendez-vous {} supprimé avec succès", id);
    }

    @Override
    @Transactional
    public void traiterConsultationAjoutee(Long consultationId, String patientId, String medecinId) {
        rendezVousRepository.findTopByPatientIdAndCreneauProfessionnelIdAndStatutOrderByCreneauDateDebutDesc(
                patientId, medecinId, StatutRdv.CONFIRME
        ).ifPresent(rdv -> {
            rdv.terminer(consultationId);
            rendezVousRepository.save(rdv);
            waitlistService.marquerDemandeTermineePourRendezVous(rdv.getId());
            log.info("Rendez-vous {} clôturé (TERMINE) suite à la consultation du patient {} chez le médecin {}",
                    rdv.getId(), patientId, medecinId);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public RendezVousResponse getRendezVousParConsultation(Long consultationId) {
        return rendezVousRepository.findFirstByConsultationId(consultationId)
                .map(this::mapToRendezVousResponse)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Aucun rendez-vous associé à la consultation " + consultationId));
    }

    @Override
    @Transactional(readOnly = true)
    public RendezVousResponse getDernierRendezVousConfirme(String patientId, String professionnelId) {
        return rendezVousRepository.findTopByPatientIdAndCreneauProfessionnelIdAndStatutOrderByCreneauDateDebutDesc(
                        patientId, professionnelId, StatutRdv.CONFIRME)
                .map(this::mapToRendezVousResponse)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Aucun rendez-vous confirmé entre le patient " + patientId
                                + " et le professionnel " + professionnelId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CreneauResponse> getCreneauxAlternatifs(Long rendezVousId) {
        RendezVous rdv = rendezVousRepository.findById(rendezVousId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rendez-vous introuvable"));
        if (rdv.getCreneau() == null) {
            return List.of();
        }
        LocalDateTime maintenant = LocalDateTime.now();
        return getCreneauxLibres(rdv.getCreneau().getProfessionnelId(), null).stream()
                .filter(c -> c.getDateDebut().isAfter(maintenant) && !c.getId().equals(rdv.getCreneau().getId()))
                .toList();
    }

    @Override
    @Transactional
    public RendezVousResponse reprogrammerRendezVous(Long rendezVousId, Long nouveauCreneauId, String actorId, String actorRole) {
        RendezVous rdvInitial = rendezVousRepository.findByIdForUpdate(rendezVousId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rendez-vous introuvable"));

        if (actorId != null && "PATIENT".equalsIgnoreCase(actorRole)
                && !actorId.equalsIgnoreCase(rdvInitial.getPatientId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Accès refusé : vous ne pouvez reprogrammer que vos propres rendez-vous");
        }
        if (rdvInitial.getStatut() != StatutRdv.A_REPROGRAMMER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Seul un rendez-vous au statut A_REPROGRAMMER peut être reprogrammé");
        }

        Creneau nouveauCreneau = creneauRepository.findByIdForUpdate(nouveauCreneauId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nouveau créneau introuvable"));

        Creneau ancienCreneau = rdvInitial.getCreneau();
        if (ancienCreneau != null && !ancienCreneau.getProfessionnelId().equals(nouveauCreneau.getProfessionnelId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le nouveau créneau doit appartenir au même professionnel");
        }
        if (estPendantPauseDejeuner(nouveauCreneau.getDateDebut(), nouveauCreneau.getDateFin())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Impossible de reprogrammer entre 12h00 et 14h00 (pause des professionnels)");
        }
        if (nouveauCreneau.estBloque() || indisponibiliteRepository.existsChevauchementActif(
                nouveauCreneau.getProfessionnelId(), nouveauCreneau.getDateDebut(), nouveauCreneau.getDateFin(), null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce créneau est bloqué par une indisponibilité");
        }
        waitlistService.libererSiReservationExpiree(nouveauCreneau.getId());
        if (!nouveauCreneau.estLibre()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce créneau est déjà réservé");
        }

        LocalDateTime maintenant = LocalDateTime.now();
        RendezVous nouveauRdv = nouveauCreneau.getRendezVous();
        if (nouveauRdv == null) {
            nouveauRdv = RendezVous.builder().creneau(nouveauCreneau).build();
            nouveauCreneau.setRendezVous(nouveauRdv);
        }
        nouveauRdv.setPatientId(rdvInitial.getPatientId());
        nouveauRdv.setMotif(rdvInitial.getMotif());
        nouveauRdv.setDescription(rdvInitial.getDescription());
        nouveauRdv.setStatut(StatutRdv.CONFIRME);
        nouveauRdv.setAnalyseId(rdvInitial.getAnalyseId());
        nouveauRdv.setIndisponibiliteId(null);
        nouveauRdv.setReprogrammeDepuisId(rdvInitial.getId());
        nouveauRdv.setReprogrammationRefusee(false);
        nouveauRdv.setDateReprogrammation(maintenant);

        RendezVous savedNouveau = rendezVousRepository.saveAndFlush(nouveauRdv);

        rdvInitial.setStatut(StatutRdv.REPROGRAMME);
        rdvInitial.setNouveauRendezVousId(savedNouveau.getId());
        rdvInitial.setDateReprogrammation(maintenant);
        rendezVousRepository.saveAndFlush(rdvInitial);

        notificationAttenteRepository.save(NotificationAttente.builder()
                .patientId(savedNouveau.getPatientId())
                .demandeAttenteId(0L)
                .creneauId(nouveauCreneau.getId())
                .type("CONFIRMATION")
                .titre("Rendez-vous reprogrammé")
                .message(String.format("Votre rendez-vous #%d a été reprogrammé sur le créneau #%d (%s).",
                        rdvInitial.getId(), nouveauCreneau.getId(), nouveauCreneau.getDateDebut()))
                .dateCreation(maintenant)
                .lue(false)
                .build());

        eventPublisher.publierRendezVousConfirme(new RendezVousConfirmeEvent(
                savedNouveau.getId(),
                savedNouveau.getPatientId(),
                nouveauCreneau.getProfessionnelId(),
                nouveauCreneau.getTypeProfessionnel().name(),
                savedNouveau.getAnalyseId(),
                nouveauCreneau.getDateDebut()
        ));

        eventPublisher.publierRendezVousReprogramme(new RendezVousReprogrammeEvent(
                rdvInitial.getId(),
                savedNouveau.getId(),
                savedNouveau.getPatientId(),
                nouveauCreneau.getProfessionnelId(),
                ancienCreneau != null ? ancienCreneau.getId() : null,
                nouveauCreneau.getId(),
                nouveauCreneau.getDateDebut(),
                nouveauCreneau.getDateFin()
        ));

        return mapToRendezVousResponse(savedNouveau);
    }

    @Override
    @Transactional
    public RendezVousResponse refuserReprogrammation(Long rendezVousId, String actorId, String actorRole) {
        RendezVous rdv = rendezVousRepository.findByIdForUpdate(rendezVousId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rendez-vous introuvable"));

        if (actorId != null && "PATIENT".equalsIgnoreCase(actorRole)
                && !actorId.equalsIgnoreCase(rdv.getPatientId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Accès refusé : vous ne pouvez gérer que vos propres rendez-vous");
        }
        if (rdv.getStatut() != StatutRdv.A_REPROGRAMMER) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Seul un rendez-vous A_REPROGRAMMER peut enregistrer un refus d'alternative");
        }

        // Traitement explicite sans suppression silencieuse : l'historique et le statut A_REPROGRAMMER sont conservés
        rdv.setReprogrammationRefusee(true);
        RendezVous saved = rendezVousRepository.saveAndFlush(rdv);

        Creneau creneau = saved.getCreneau();
        notificationAttenteRepository.save(NotificationAttente.builder()
                .patientId(rdv.getPatientId())
                .demandeAttenteId(0L)
                .creneauId(creneau != null ? creneau.getId() : null)
                .type("REPROGRAMMATION")
                .titre("Propositions alternatives refusées")
                .message(String.format("Vous avez décliné les créneaux alternatifs pour le rendez-vous #%d. Le rendez-vous reste conservé en attente de reprogrammation ou d'annulation explicite.",
                        rdv.getId()))
                .dateCreation(LocalDateTime.now())
                .lue(false)
                .build());

        eventPublisher.publierRendezVousReprogrammationRefusee(new RendezVousReprogrammationRefuseeEvent(
                saved.getId(),
                saved.getIndisponibiliteId(),
                saved.getPatientId(),
                creneau != null ? creneau.getProfessionnelId() : null,
                creneau != null && creneau.getTypeProfessionnel() != null ? creneau.getTypeProfessionnel().name() : null,
                creneau != null ? creneau.getDateDebut() : null,
                creneau != null ? creneau.getDateFin() : null,
                LocalDateTime.now()
        ));

        return mapToRendezVousResponse(saved);
    }

    private CreneauResponse mapToCreneauResponse(Creneau c) {
        return CreneauResponse.builder()
                .id(c.getId())
                .professionnelId(c.getProfessionnelId())
                .typeProfessionnel(c.getTypeProfessionnel())
                .dateDebut(c.getDateDebut())
                .dateFin(c.getDateFin())
                .libre(c.estLibre())
                .bloque(c.estBloque())
                .bloqueParIndisponibiliteId(c.getBloqueParIndisponibiliteId())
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
                .consultationId(rdv.getConsultationId())
                .build();
    }
}
