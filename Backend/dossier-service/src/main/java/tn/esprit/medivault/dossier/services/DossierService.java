package tn.esprit.medivault.dossier.services;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.medivault.dossier.clients.RendezvousClient;
import tn.esprit.medivault.dossier.clients.UserClient;
import tn.esprit.medivault.dossier.dto.*;
import tn.esprit.medivault.dossier.entities.*;
import tn.esprit.medivault.dossier.exceptions.AccesRefuseException;
import tn.esprit.medivault.dossier.exceptions.DossierNotFoundException;
import tn.esprit.medivault.dossier.exceptions.RequeteInvalideException;
import tn.esprit.medivault.dossier.messaging.DossierEventPublisher;
import tn.esprit.medivault.dossier.messaging.events.AccesAccordeEvent;
import tn.esprit.medivault.dossier.messaging.events.AccesRetireEvent;
import tn.esprit.medivault.dossier.messaging.events.ConsultationAjouteeEvent;
import tn.esprit.medivault.dossier.repositories.AccesDossierRepository;
import tn.esprit.medivault.dossier.repositories.ConsultationRepository;
import tn.esprit.medivault.dossier.repositories.DossierRepository;
import tn.esprit.medivault.dossier.repositories.LienDossierRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.Comparator;

@Service
@RequiredArgsConstructor
public class DossierService {

    private final DossierRepository dossierRepository;
    private final ConsultationRepository consultationRepository;
    private final AccesDossierRepository accesDossierRepository;
    private final LienDossierRepository lienDossierRepository;
    private final DossierMapper dossierMapper;
    private final DossierEventPublisher eventPublisher;
    private final UserClient userClient;
    private final RendezvousClient rendezvousClient;

    static final String ROLE_MEDECIN = "MEDECIN";

    // ---- Lecture ----

    @Transactional(readOnly = true)
    public DossierResponse getDossierByPatientId(String patientId) {
        Dossier dossier = dossierRepository.findByPatientId(patientId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucun dossier trouvé pour le patient : " + patientId));

        List<ConsultationResponse> consultations = consultationRepository
                .findByDossierIdOrderByDateDesc(dossier.getId())
                .stream()
                .map(dossierMapper::toConsultationResponse)
                .toList();

        return dossierMapper.toDossierResponse(dossier, consultations);
    }

    @Transactional(readOnly = true)
    public AllergiesResponse getAllergies(String patientId) {
        Dossier dossier = dossierRepository.findByPatientId(patientId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucun dossier trouvé pour le patient : " + patientId));

        return dossierMapper.toAllergiesResponse(dossier);
    }

    @Transactional(readOnly = true)
    public AccesJustificationResponse verifierAcces(String patientId, String professionnelId) {
        // Pas encore de dossier = aucune justification d'accès : réponse autorise=false (le service
        // appelant renvoie 403), et non 404, que le fallback Feign transformerait en 503.
        boolean autorise = dossierRepository.findByPatientId(patientId)
                .map(dossier -> accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(
                        dossier.getId(), professionnelId, StatutAcces.ACTIF))
                .orElse(false);

        return new AccesJustificationResponse(patientId, professionnelId, autorise);
    }

    @Transactional(readOnly = true)
    public PageResponse<ConsultationResponse> listerConsultations(
            Long dossierId, String medecinId, LocalDate du, LocalDate au, Pageable pageable) {

        // Vérification dossier
        dossierRepository.findById(dossierId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucun dossier trouvé avec l'id : " + dossierId));

        // Validation des filtres de date
        if (du != null && au != null && du.isAfter(au)) {
            throw new RequeteInvalideException("La date de début 'du' (" + du + ") ne peut pas être postérieure à la date de fin 'au' (" + au + ").");
        }

        // Tri toujours par date décroissante
        Pageable sorted = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), 100),
                Sort.by(Sort.Direction.DESC, "date")
        );

        Page<Consultation> page = consultationRepository.findFiltered(dossierId, medecinId, du, au, sorted);

        List<ConsultationResponse> content = page.getContent().stream()
                .map(dossierMapper::toConsultationResponse)
                .toList();

        return new PageResponse<>(content, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    // ---- Écriture ----

    @Transactional
    public ConsultationResponse ajouterConsultation(Long dossierId, ConsultationRequest req) {
        verifierMedecin(req.medecinId());

        Dossier dossier = dossierRepository.findById(dossierId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucun dossier trouvé avec l'id : " + dossierId));

        boolean acces = accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(
                dossierId, req.medecinId(), StatutAcces.ACTIF);

        if (!acces) {
            throw new AccesRefuseException(
                    "Le médecin n'a pas d'accès actif au dossier");
        }

        // Appel synchrone (OpenFeign) vers rendezvous-service : la consultation doit correspondre
        // à un rendez-vous CONFIRME entre ce patient et ce médecin (sinon 403, service en panne : 503).
        RendezVousResponse rendezVous = rendezvousClient.rendezVousConfirme(dossier.getPatientId(), req.medecinId());

        Consultation consultation = Consultation.builder()
                .medecinId(req.medecinId())
                .rendezVousId(rendezVous.id())
                .date(LocalDateTime.now())
                .motif(req.motif())
                .diagnostic(req.diagnostic())
                .observations(req.observations())
                .analysesDemandees(req.analysesDemandees() != null ? new ArrayList<>(req.analysesDemandees()) : new ArrayList<>())
                .dossier(dossier)
                .build();

        Consultation saved = consultationRepository.save(consultation);

        // Publication de l'événement APRÈS le save (même transaction) — solution simple sans @TransactionalEventListener.
        // Si RabbitMQ est indisponible, le publisher absorbe l'erreur et la consultation reste enregistrée.
        eventPublisher.publierConsultationAjoutee(new ConsultationAjouteeEvent(
                saved.getId(),
                dossier.getPatientId(),
                saved.getMedecinId(),
                saved.getAnalysesDemandees(),
                saved.getDate()
        ));

        return dossierMapper.toConsultationResponse(saved);
    }

    @Transactional
    public ConsultationResponse modifierConsultation(Long dossierId, Long consultationId, ConsultationUpdateRequest req) {
        verifierMedecin(req.medecinId());

        // Le dossier doit exister (sinon 404)
        dossierRepository.findById(dossierId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucun dossier trouvé avec l'id : " + dossierId));

        Consultation consultation = consultationRepository.findByIdAndDossierId(consultationId, dossierId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucune consultation trouvée avec l'id " + consultationId + " pour le dossier " + dossierId));

        boolean acces = accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(
                dossierId, req.medecinId(), StatutAcces.ACTIF);

        if (!acces) {
            throw new AccesRefuseException(
                    "Le médecin n'a pas d'accès actif au dossier");
        }

        if (!consultation.getMedecinId().equals(req.medecinId())) {
            throw new AccesRefuseException(
                    "Seul le médecin auteur (" + consultation.getMedecinId() + ") peut modifier cette consultation");
        }

        consultation.setMotif(req.motif());
        consultation.setDiagnostic(req.diagnostic());
        consultation.setObservations(req.observations());

        Consultation saved = consultationRepository.save(consultation);

        return dossierMapper.toConsultationResponse(saved);
    }

    @Transactional
    public void supprimerConsultation(Long dossierId, Long consultationId, String medecinId) {
        verifierMedecin(medecinId);

        Dossier dossier = dossierRepository.findById(dossierId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucun dossier trouvé avec l'id : " + dossierId));

        Consultation consultation = consultationRepository.findByIdAndDossierId(consultationId, dossierId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucune consultation trouvée avec l'id " + consultationId + " pour le dossier " + dossierId));

        boolean acces = accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(
                dossierId, medecinId, StatutAcces.ACTIF);

        if (!acces) {
            throw new AccesRefuseException(
                    "Le médecin n'a pas d'accès actif au dossier");
        }

        if (!consultation.getMedecinId().equals(medecinId)) {
            throw new AccesRefuseException(
                    "Seul le médecin auteur (" + consultation.getMedecinId() + ") peut supprimer cette consultation");
        }

        dossier.getConsultations().removeIf(c -> c.getId() != null && c.getId().equals(consultationId));
        dossierRepository.save(dossier);
    }

    /**
     * Le médecin renseigne groupe sanguin, allergies et antécédents. Mêmes règles que pour les consultations :
     * médecin existant et actif (OpenFeign -> user-service) et accès ACTIF au dossier (donné par un rendez-vous confirmé).
     * Allergies nettoyées : sans vide ni doublon (casse ignorée).
     */
    @Transactional
    public DossierResponse modifierInformationsMedicales(Long dossierId, InformationsMedicalesRequest req) {
        verifierMedecin(req.medecinId());
        Dossier dossier = dossierRepository.findById(dossierId)
                .orElseThrow(() -> new DossierNotFoundException("Aucun dossier trouvé avec l'id : " + dossierId));
        if (!accesDossierRepository.existsByDossierIdAndProfessionnelIdAndStatut(
                dossierId, req.medecinId(), StatutAcces.ACTIF)) {
            throw new AccesRefuseException(
                    "Le médecin n'a pas d'accès actif au dossier");
        }
        if (req.groupeSanguin() != null) dossier.setGroupeSanguin(req.groupeSanguin());
        if (req.allergies() != null) {
            java.util.Map<String, String> uniques = new java.util.LinkedHashMap<>();
            req.allergies().stream()
                    .filter(a -> a != null && !a.isBlank())
                    .map(String::trim)
                    .forEach(a -> uniques.putIfAbsent(a.toLowerCase(java.util.Locale.ROOT), a));
            dossier.getAllergies().clear();
            dossier.getAllergies().addAll(uniques.values());
        }
        if (req.antecedents() != null) {
            dossier.setAntecedents(req.antecedents().isBlank() ? null : req.antecedents().trim());
        }
        Dossier saved = dossierRepository.save(dossier);
        List<ConsultationResponse> consultations = consultationRepository
                .findByDossierIdOrderByDateDesc(saved.getId()).stream()
                .map(dossierMapper::toConsultationResponse).toList();
        return dossierMapper.toDossierResponse(saved, consultations);
    }

    /**
     * Contrat « dossier -> user : le professionnel existe et est actif ? », vérifié avant toute autre règle.
     * Introuvable, inactif ou autre rôle que MEDECIN : 403. user-service indisponible : 503 (fallback Feign).
     */
    private void verifierMedecin(String medecinId) {
        if (medecinId == null || medecinId.isBlank()) {
            throw new AccesRefuseException("Aucun médecin indiqué : opération sur la consultation refusée");
        }
        UtilisateurResponse compte = userClient.trouverUtilisateur(medecinId);
        if (compte == null) {
            throw new AccesRefuseException("Le compte " + medecinId + " est introuvable dans user-service");
        }
        if (!ROLE_MEDECIN.equals(compte.role())) {
            throw new AccesRefuseException("Le compte " + medecinId + " n'est pas un médecin (rôle "
                    + compte.role() + ") : opération sur la consultation refusée");
        }
        if (!compte.actif()) {
            throw new AccesRefuseException("Le compte du médecin " + medecinId
                    + " est désactivé : opération sur la consultation refusée");
        }
    }

    @Transactional
    public AccesResponse retirerAcces(Long dossierId, String professionnelId) {
        AccesDossier acces = accesDossierRepository
                .findByDossierIdAndProfessionnelId(dossierId, professionnelId)
                .orElseThrow(() -> new DossierNotFoundException(
                        "Aucun accès trouvé pour le professionnel " + professionnelId
                                + " sur le dossier " + dossierId));

        acces.setStatut(StatutAcces.RETIRE);
        acces.setDateRetrait(LocalDateTime.now());

        AccesDossier saved = accesDossierRepository.save(acces);
        return dossierMapper.toAccesResponse(saved);
    }

    @Transactional
    public Dossier creerDossierVide(String patientId) {
        return dossierRepository.findByPatientId(patientId)
                .orElseGet(() -> dossierRepository.save(new Dossier(patientId)));
    }

    @Transactional
    public void accorderAcces(String patientId, String professionnelId) {
        Dossier dossier = creerDossierVide(patientId);

        AccesDossier acces = accesDossierRepository
                .findByDossierIdAndProfessionnelId(dossier.getId(), professionnelId)
                .orElse(null);

        if (acces != null) {
            // Réactiver l'accès existant
            acces.setStatut(StatutAcces.ACTIF);
            acces.setDateAccord(LocalDateTime.now());
            acces.setDateRetrait(null);
            accesDossierRepository.save(acces);
        } else {
            // Créer un nouvel accès
            AccesDossier nouvelAcces = AccesDossier.builder()
                    .professionnelId(professionnelId)
                    .statut(StatutAcces.ACTIF)
                    .dateAccord(LocalDateTime.now())
                    .dossier(dossier)
                    .build();
            accesDossierRepository.save(nouvelAcces);
        }

        // Événement publié : le patient est informé que ce professionnel a accès à son dossier.
        eventPublisher.publierAccesAccorde(new AccesAccordeEvent(patientId, professionnelId, LocalDateTime.now()));
    }

    @Transactional
    public void retirerAccesParPatient(String patientId, String professionnelId) {
        dossierRepository.findByPatientId(patientId).ifPresent(dossier -> {
            accesDossierRepository.findByDossierIdAndProfessionnelId(dossier.getId(), professionnelId)
                    .ifPresent(acces -> {
                        acces.setStatut(StatutAcces.RETIRE);
                        acces.setDateRetrait(LocalDateTime.now());
                        accesDossierRepository.save(acces);
                        // Événement publié : le patient est informé que l'accès de ce professionnel est retiré.
                        eventPublisher.publierAccesRetire(new AccesRetireEvent(patientId, professionnelId, LocalDateTime.now()));
                    });
        });
    }

    /** Tous les patients : chaque patient reçoit un dossier à son inscription (événement UtilisateurCree). */
    @Transactional(readOnly = true)
    public List<PatientResponse> tousLesPatients() {
        return dossierRepository.findAll(Sort.by("patientId")).stream()
                .map(d -> new PatientResponse(d.getPatientId(), d.getId()))
                .toList();
    }

    /**
     * Patients du médecin : ceux qu'il a déjà reçus en consultation (les plus récents d'abord), puis ceux dont il a
     * un accès ACTIF au dossier (rendez-vous confirmé) sans consultation encore : il peut leur en ajouter une.
     */
    @Transactional(readOnly = true)
    public List<PatientMedecinResponse> patientsDuMedecin(String medecinId) {
        List<PatientMedecinResponse> patients = new ArrayList<>(consultationRepository.findPatientsDuMedecin(medecinId));
        Set<String> dejaVus = new HashSet<>();
        patients.forEach(p -> dejaVus.add(p.patientId()));
        accesDossierRepository.findByProfessionnelIdAndStatut(medecinId, StatutAcces.ACTIF).stream()
                .map(AccesDossier::getDossier)
                .filter(d -> dejaVus.add(d.getPatientId()))
                .sorted(Comparator.comparing(Dossier::getPatientId))
                .forEach(d -> patients.add(new PatientMedecinResponse(d.getPatientId(), d.getId(), 0L, null)));
        return patients;
    }

    /**
     * Ajoute l'ordonnance au dossier du patient, ou met à jour le lien s'il existe déjà (clé : code de l'ordonnance).
     * Appelé à la création (OrdonnanceCreee) et à chaque changement de statut (OrdonnanceStatutModifie) :
     * une ordonnance validée par la pharmacie apparaît donc dans le dossier même si sa création n'avait pas été reçue.
     *
     * @param ecraserStatut false à la création : un statut déjà reçu (validation, délivrance) n'est pas écrasé
     */
    @Transactional
    public LienDossier enregistrerOrdonnance(String patientId, Long ordonnanceId, String code, LocalDateTime date,
                                            String medecinId, String statut, boolean ecraserStatut) {
        Dossier dossier = creerDossierVide(patientId);
        LienDossier lien = lienDossierRepository
                .findByDossierIdAndTypeAndReferenceId(dossier.getId(), TypeLien.ORDONNANCE, code)
                .orElseGet(() -> LienDossier.builder()
                        .type(TypeLien.ORDONNANCE)
                        .referenceId(code)
                        .libelle("Ordonnance " + code)
                        .dossier(dossier)
                        .build());
        if (ordonnanceId != null) lien.setOrdonnanceId(ordonnanceId);
        if (lien.getDate() == null) lien.setDate(date);
        if (lien.getAuteurId() == null) lien.setAuteurId(medecinId);
        if (statut != null && (ecraserStatut || lien.getStatut() == null)) lien.setStatut(statut);
        return lienDossierRepository.save(lien);
    }

    @Transactional
    public void ajouterLien(String patientId, TypeLien type, String referenceId, LocalDateTime date, String auteurId, String libelle) {
        Dossier dossier = creerDossierVide(patientId);

        boolean exists = lienDossierRepository.existsByDossierIdAndTypeAndReferenceId(dossier.getId(), type, referenceId);
        if (exists) {
            return;
        }

        LienDossier lien = LienDossier.builder()
                .type(type)
                .referenceId(referenceId)
                .date(date)
                .auteurId(auteurId)
                .libelle(libelle)
                .dossier(dossier)
                .build();

        lienDossierRepository.save(lien);
    }
}