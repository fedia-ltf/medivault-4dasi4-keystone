package tn.esprit.medivault.rendezvous.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.medivault.rendezvous.dto.IndisponibiliteRequest;
import tn.esprit.medivault.rendezvous.dto.IndisponibiliteResponse;
import tn.esprit.medivault.rendezvous.dto.NotificationAttenteResponse;
import tn.esprit.medivault.rendezvous.dto.RendezVousResponse;
import tn.esprit.medivault.rendezvous.entity.Creneau;
import tn.esprit.medivault.rendezvous.entity.Indisponibilite;
import tn.esprit.medivault.rendezvous.entity.NotificationAttente;
import tn.esprit.medivault.rendezvous.entity.RendezVous;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;
import tn.esprit.medivault.rendezvous.enums.StatutIndisponibilite;
import tn.esprit.medivault.rendezvous.enums.StatutRdv;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;
import tn.esprit.medivault.rendezvous.event.IndisponibiliteAnnuleeEvent;
import tn.esprit.medivault.rendezvous.event.IndisponibiliteCreeeEvent;
import tn.esprit.medivault.rendezvous.event.RendezVousAReprogrammerEvent;
import tn.esprit.medivault.rendezvous.messaging.RendezvousEventPublisher;
import tn.esprit.medivault.rendezvous.messaging.WaitlistNotificationStreamService;
import tn.esprit.medivault.rendezvous.repository.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class IndisponibiliteServiceImpl implements IIndisponibiliteService {

    private static final DateTimeFormatter FORMAT_DATE_FR = DateTimeFormatter.ofPattern("EEEE dd/MM", Locale.FRENCH);
    private static final DateTimeFormatter FORMAT_HEURE_FR = DateTimeFormatter.ofPattern("HH:mm");

    private final IndisponibiliteRepository indisponibiliteRepository;
    private final CreneauRepository creneauRepository;
    private final RendezVousRepository rendezVousRepository;
    private final DemandeAttenteRepository demandeAttenteRepository;
    private final PropositionAttenteRepository propositionAttenteRepository;
    private final NotificationAttenteRepository notificationAttenteRepository;
    private final RendezvousEventPublisher eventPublisher;
    private final WaitlistNotificationStreamService notificationStreamService;
    private final IWaitlistService waitlistService;

    @Override
    @Transactional(readOnly = true)
    public List<RendezVousResponse> apercuRendezVousImpactes(
            String professionnelId, LocalDateTime dateDebut, LocalDateTime dateFin, String actorId, String actorRole) {

        verifierAutorisationProfessionnel(professionnelId, actorId, actorRole);
        validerPlage(dateDebut, dateFin);

        return rendezVousRepository.findImpactesParPeriode(professionnelId, StatutRdv.CONFIRME, dateDebut, dateFin)
                .stream()
                .map(this::mapToRendezVousResponse)
                .toList();
    }

    @Override
    @Transactional
    public IndisponibiliteResponse creerIndisponibilite(IndisponibiliteRequest request, String actorId, String actorRole) {
        verifierAutorisationProfessionnel(request.getProfessionnelId(), actorId, actorRole);
        validerPlage(request.getDateDebut(), request.getDateFin());

        if (indisponibiliteRepository.existsChevauchementActif(
                request.getProfessionnelId(), request.getDateDebut(), request.getDateFin(), null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Une indisponibilité active existe déjà sur cette période");
        }

        List<RendezVous> rdvImpactesAvant = rendezVousRepository.findImpactesParPeriode(
                request.getProfessionnelId(), StatutRdv.CONFIRME, request.getDateDebut(), request.getDateFin());

        if (!rdvImpactesAvant.isEmpty() && Boolean.FALSE.equals(request.getConfirmerImpact())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    rdvImpactesAvant.size() + " rendez-vous confirmé(s) sont impacté(s) sur cette période : veuillez confirmer le blocage.");
        }

        TypeProfessionnel type = request.getTypeProfessionnel() != null
                ? request.getTypeProfessionnel()
                : (request.getProfessionnelId().toLowerCase().contains("labo")
                    ? TypeProfessionnel.LABORANTIN : TypeProfessionnel.MEDECIN);

        Indisponibilite indispo = indisponibiliteRepository.saveAndFlush(Indisponibilite.builder()
                .professionnelId(request.getProfessionnelId())
                .typeProfessionnel(type)
                .dateDebut(request.getDateDebut())
                .dateFin(request.getDateFin())
                .motif(request.getMotif().trim())
                .dateCreation(LocalDateTime.now())
                .statut(StatutIndisponibilite.ACTIVE)
                .build());

        List<Creneau> creneauxChevauchants = creneauRepository.findChevauchantsForUpdate(
                indispo.getProfessionnelId(), indispo.getDateDebut(), indispo.getDateFin());

        List<RendezVous> rdvImpactes = bloquerCreneauxEtImpactes(indispo, creneauxChevauchants);

        eventPublisher.publierIndisponibiliteCreee(new IndisponibiliteCreeeEvent(
                indispo.getId(),
                indispo.getProfessionnelId(),
                indispo.getTypeProfessionnel().name(),
                indispo.getDateDebut(),
                indispo.getDateFin(),
                indispo.getMotif(),
                creneauxChevauchants.size(),
                rdvImpactes.size()
        ));

        log.info("Indisponibilité #{} créée pour {} ({} -> {}), {} créneau(x) bloqué(s), {} RDV à reprogrammer",
                indispo.getId(), indispo.getProfessionnelId(), indispo.getDateDebut(), indispo.getDateFin(),
                creneauxChevauchants.size(), rdvImpactes.size());

        return mapToResponse(indispo, creneauxChevauchants.size(), rdvImpactes);
    }

    @Override
    @Transactional(readOnly = true)
    public List<IndisponibiliteResponse> getIndisponibilitesProfessionnel(
            String professionnelId, String actorId, String actorRole) {

        verifierAutorisationProfessionnel(professionnelId, actorId, actorRole);
        return indisponibiliteRepository.findByProfessionnelIdOrderByDateDebutDesc(professionnelId)
                .stream()
                .map(i -> {
                    List<RendezVous> impactes = rendezVousRepository.findByIndisponibiliteIdOrderByCreneauDateDebutAsc(i.getId());
                    int nbBloques = i.getStatut() == StatutIndisponibilite.ACTIVE
                            ? creneauRepository.findByBloqueParIndisponibiliteIdForUpdate(i.getId()).size()
                            : 0;
                    return mapToResponse(i, nbBloques, impactes);
                })
                .toList();
    }

    @Override
    @Transactional
    public IndisponibiliteResponse modifierIndisponibilite(
            Long id, IndisponibiliteRequest request, String actorId, String actorRole) {

        Indisponibilite indispo = indisponibiliteRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Indisponibilité introuvable"));

        verifierAutorisationProfessionnel(indispo.getProfessionnelId(), actorId, actorRole);

        if (indispo.getStatut() != StatutIndisponibilite.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Seule une indisponibilité ACTIVE peut être modifiée");
        }

        validerPlage(request.getDateDebut(), request.getDateFin());

        if (indisponibiliteRepository.existsChevauchementActif(
                indispo.getProfessionnelId(), request.getDateDebut(), request.getDateFin(), id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Une autre indisponibilité active chevauche cette période");
        }

        List<RendezVous> rdvImpactesNouveau = rendezVousRepository.findImpactesParPeriode(
                indispo.getProfessionnelId(), StatutRdv.CONFIRME, request.getDateDebut(), request.getDateFin());
        if (!rdvImpactesNouveau.isEmpty() && Boolean.FALSE.equals(request.getConfirmerImpact())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    rdvImpactesNouveau.size() + " rendez-vous confirmé(s) sont impacté(s) sur cette nouvelle période : veuillez confirmer.");
        }

        indispo.setDateDebut(request.getDateDebut());
        indispo.setDateFin(request.getDateFin());
        indispo.setMotif(request.getMotif().trim());
        indisponibiliteRepository.saveAndFlush(indispo);

        // 1. Débloquer les créneaux qui ne sont plus dans la nouvelle période
        List<Creneau> anciensBloques = creneauRepository.findByBloqueParIndisponibiliteIdForUpdate(id);
        List<Long> creneauxLiberes = new ArrayList<>();
        LocalDateTime maintenant = LocalDateTime.now();

        for (Creneau c : anciensBloques) {
            boolean toujoursCouvert = c.getDateDebut().isBefore(indispo.getDateFin())
                    && c.getDateFin().isAfter(indispo.getDateDebut());
            if (!toujoursCouvert) {
                c.setBloqueParIndisponibiliteId(null);
                creneauRepository.saveAndFlush(c);
                if (c.getDateDebut().isAfter(maintenant) && c.estLibre()) {
                    creneauxLiberes.add(c.getId());
                }
            }
        }

        // 2. Bloquer les créneaux de la nouvelle période
        List<Creneau> nouveauxChevauchants = creneauRepository.findChevauchantsForUpdate(
                indispo.getProfessionnelId(), indispo.getDateDebut(), indispo.getDateFin());
        List<RendezVous> nouveauxImpactes = bloquerCreneauxEtImpactes(indispo, nouveauxChevauchants);

        // 3. Relancer Smart Waitlist sur les créneaux éventuellement libérés
        creneauxLiberes.forEach(waitlistService::rechercherEtProposerPourCreneau);

        return mapToResponse(indispo, nouveauxChevauchants.size(), nouveauxImpactes);
    }

    @Override
    @Transactional
    public IndisponibiliteResponse annulerIndisponibilite(Long id, String actorId, String actorRole) {
        Indisponibilite indispo = indisponibiliteRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Indisponibilité introuvable"));

        verifierAutorisationProfessionnel(indispo.getProfessionnelId(), actorId, actorRole);

        if (indispo.getStatut() != StatutIndisponibilite.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cette indisponibilité est déjà au statut " + indispo.getStatut());
        }
        if (indispo.getDateFin().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible d'annuler une indisponibilité déjà passée");
        }

        indispo.setStatut(StatutIndisponibilite.ANNULEE);
        indisponibiliteRepository.saveAndFlush(indispo);

        List<Creneau> bloques = creneauRepository.findByBloqueParIndisponibiliteIdForUpdate(id);
        List<Long> aReproposer = new ArrayList<>();
        LocalDateTime maintenant = LocalDateTime.now();

        for (Creneau c : bloques) {
            c.setBloqueParIndisponibiliteId(null);
            creneauRepository.saveAndFlush(c);
            if (c.getDateDebut().isAfter(maintenant) && c.estLibre()) {
                aReproposer.add(c.getId());
            }
        }

        eventPublisher.publierIndisponibiliteAnnulee(new IndisponibiliteAnnuleeEvent(
                indispo.getId(),
                indispo.getProfessionnelId(),
                indispo.getDateDebut(),
                indispo.getDateFin(),
                bloques.size()
        ));

        // Réintégration Smart Waitlist sur tous les créneaux redevenus libres
        aReproposer.forEach(waitlistService::rechercherEtProposerPourCreneau);

        log.info("Indisponibilité #{} annulée : {} créneau(x) débloqué(s), {} relancé(s) vers Smart Waitlist",
                id, bloques.size(), aReproposer.size());

        List<RendezVous> impactes = rendezVousRepository.findByIndisponibiliteIdOrderByCreneauDateDebutAsc(id);
        return mapToResponse(indispo, 0, impactes);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RendezVousResponse> getRendezVousImpactes(Long indisponibiliteId, String actorId, String actorRole) {
        Indisponibilite indispo = indisponibiliteRepository.findById(indisponibiliteId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Indisponibilité introuvable"));

        verifierAutorisationProfessionnel(indispo.getProfessionnelId(), actorId, actorRole);

        return rendezVousRepository.findByIndisponibiliteIdOrderByCreneauDateDebutAsc(indisponibiliteId)
                .stream()
                .map(this::mapToRendezVousResponse)
                .toList();
    }

    @Override
    @Transactional
    public int cloturerIndisponibilitesTerminees() {
        LocalDateTime maintenant = LocalDateTime.now();
        List<Indisponibilite> passees = indisponibiliteRepository
                .findByStatutAndDateFinBefore(StatutIndisponibilite.ACTIVE, maintenant);
        for (Indisponibilite i : passees) {
            i.setStatut(StatutIndisponibilite.TERMINEE);
            indisponibiliteRepository.save(i);
            List<Creneau> bloques = creneauRepository.findByBloqueParIndisponibiliteIdForUpdate(i.getId());
            for (Creneau c : bloques) {
                c.setBloqueParIndisponibiliteId(null);
                creneauRepository.save(c);
            }
        }
        return passees.size();
    }

    // ------------------------------------------------------------------ Helpers privés

    private List<RendezVous> bloquerCreneauxEtImpactes(Indisponibilite indispo, List<Creneau> creneaux) {
        LocalDateTime maintenant = LocalDateTime.now();
        List<RendezVous> impactes = new ArrayList<>();

        for (Creneau c : creneaux) {
            // Annuler une éventuelle proposition Smart Waitlist en cours sur ce créneau sans pénaliser le patient
            if (c.estReserveTemporairement(maintenant)) {
                Long propId = c.getPropositionReserveeId();
                Long demandeId = c.getDemandeAttenteReserveeId();
                c.libererReservationTemporaire();

                if (propId != null) {
                    propositionAttenteRepository.findByIdForUpdate(propId).ifPresent(prop -> {
                        if (prop.getStatut() == StatutDemandeAttente.PROPOSE) {
                            prop.setStatut(StatutDemandeAttente.ANNULEE);
                            prop.setDateReponse(maintenant);
                            propositionAttenteRepository.saveAndFlush(prop);
                        }
                    });
                }
                if (demandeId != null) {
                    demandeAttenteRepository.findByIdForUpdate(demandeId).ifPresent(d -> {
                        if (d.getStatut() == StatutDemandeAttente.PROPOSE) {
                            d.setStatut(StatutDemandeAttente.EN_ATTENTE);
                            d.setCreneauProposeId(null);
                            d.setPropositionActiveId(null);
                            d.setDateExpirationProposition(null);
                            demandeAttenteRepository.saveAndFlush(d);
                            enregistrerEtDiffuserNotification(
                                    d.getPatientId(), d.getId(), propId, c.getId(),
                                    "ANNULATION",
                                    "Proposition annulée (indisponibilité)",
                                    String.format("Le créneau du %s à %s n'est plus disponible (%s). Votre demande reste EN_ATTENTE.",
                                            c.getDateDebut().format(FORMAT_DATE_FR),
                                            c.getDateDebut().format(FORMAT_HEURE_FR),
                                            indispo.getMotif())
                            );
                        }
                    });
                }
            }

            c.setBloqueParIndisponibiliteId(indispo.getId());

            RendezVous rdv = c.getRendezVous();
            if (rdv != null && rdv.getStatut() == StatutRdv.CONFIRME) {
                rdv.marquerAReprogrammer(indispo.getId());
                rendezVousRepository.saveAndFlush(rdv);
                impactes.add(rdv);

                String msg = String.format(
                        "Votre rendez-vous # %d avec %s le %s à %s doit être reprogrammé (%s). Veuillez choisir un nouveau créneau.",
                        rdv.getId(),
                        indispo.getProfessionnelId(),
                        c.getDateDebut().format(FORMAT_DATE_FR),
                        c.getDateDebut().format(FORMAT_HEURE_FR),
                        indispo.getMotif()
                );

                enregistrerEtDiffuserNotification(
                        rdv.getPatientId(), 0L, null, c.getId(),
                        "REPROGRAMMATION",
                        "Rendez-vous à reprogrammer",
                        msg
                );

                eventPublisher.publierRendezVousAReprogrammer(new RendezVousAReprogrammerEvent(
                        rdv.getId(),
                        indispo.getId(),
                        rdv.getPatientId(),
                        indispo.getProfessionnelId(),
                        indispo.getTypeProfessionnel().name(),
                        c.getDateDebut(),
                        c.getDateFin(),
                        indispo.getMotif(),
                        msg
                ));
            }
            creneauRepository.saveAndFlush(c);
        }
        return impactes;
    }

    private void enregistrerEtDiffuserNotification(
            String patientId, Long demandeId, Long propId, Long creneauId,
            String type, String titre, String message) {

        NotificationAttente notif = notificationAttenteRepository.save(NotificationAttente.builder()
                .patientId(patientId)
                .demandeAttenteId(demandeId != null ? demandeId : 0L)
                .propositionId(propId)
                .creneauId(creneauId)
                .type(type)
                .titre(titre)
                .message(message)
                .dateCreation(LocalDateTime.now())
                .lue(false)
                .build());

        NotificationAttenteResponse dto = NotificationAttenteResponse.builder()
                .id(notif.getId())
                .patientId(notif.getPatientId())
                .demandeAttenteId(notif.getDemandeAttenteId())
                .propositionId(notif.getPropositionId())
                .creneauId(notif.getCreneauId())
                .type(notif.getType())
                .titre(notif.getTitre())
                .message(notif.getMessage())
                .dateCreation(notif.getDateCreation())
                .dateExpiration(notif.getDateExpiration())
                .lue(notif.isLue())
                .build();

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

    private void verifierAutorisationProfessionnel(String professionnelId, String actorId, String actorRole) {
        if (actorRole != null && "PATIENT".equalsIgnoreCase(actorRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Accès refusé : fonctionnalité réservée aux professionnels et administrateurs");
        }
        if (actorId != null && !"ADMIN".equalsIgnoreCase(actorRole) && !actorId.equalsIgnoreCase(professionnelId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Accès refusé : vous ne pouvez gérer que vos propres indisponibilités");
        }
    }

    private void validerPlage(LocalDateTime dateDebut, LocalDateTime dateFin) {
        if (dateDebut == null || dateFin == null || !dateFin.isAfter(dateDebut)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La date/heure de fin doit être postérieure à la date/heure de début");
        }
        if (!dateFin.isAfter(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La période d'indisponibilité doit se situer dans le futur");
        }
    }

    private IndisponibiliteResponse mapToResponse(Indisponibilite i, int nbBloques, List<RendezVous> impactes) {
        List<RendezVousResponse> rdvDtos = impactes.stream().map(this::mapToRendezVousResponse).toList();
        return IndisponibiliteResponse.builder()
                .id(i.getId())
                .professionnelId(i.getProfessionnelId())
                .typeProfessionnel(i.getTypeProfessionnel())
                .dateDebut(i.getDateDebut())
                .dateFin(i.getDateFin())
                .motif(i.getMotif())
                .dateCreation(i.getDateCreation())
                .statut(i.getStatut())
                .nombreCreneauxBloques(nbBloques)
                .nombreRendezVousImpactes(rdvDtos.size())
                .rendezVousImpactes(rdvDtos)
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
