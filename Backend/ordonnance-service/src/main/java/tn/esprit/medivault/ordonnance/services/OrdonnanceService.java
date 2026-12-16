package tn.esprit.medivault.ordonnance.services;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.AmqpException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.extern.slf4j.Slf4j;
import tn.esprit.medivault.ordonnance.clients.DossierClient;
import tn.esprit.medivault.ordonnance.clients.RendezvousClient;

import tn.esprit.medivault.ordonnance.dto.*;
import tn.esprit.medivault.ordonnance.entity.*;
import tn.esprit.medivault.ordonnance.exceptions.*;
import tn.esprit.medivault.ordonnance.messaging.OrdonnanceAnnuleeEvent;
import tn.esprit.medivault.ordonnance.messaging.OrdonnanceCreeeEvent;
import tn.esprit.medivault.ordonnance.messaging.OrdonnanceCreeeMail;
import org.springframework.context.ApplicationEventPublisher;
import tn.esprit.medivault.ordonnance.messaging.OrdonnanceStatutModifieEvent;
import tn.esprit.medivault.ordonnance.messaging.RabbitConfig;
import tn.esprit.medivault.ordonnance.messaging.VenteSensibleEnregistreeEvent;
import tn.esprit.medivault.ordonnance.repository.OrdonnanceRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@Slf4j
// open-in-view=false : les lectures (GET par id, par code, par patient…) parcourent les lignes de l'ordonnance,
// il leur faut donc une transaction ; les méthodes d'écriture gardent leur propre @Transactional
@Transactional(readOnly = true)
public class OrdonnanceService {
    private final OrdonnanceRepository repository;
    private final DossierClient dossierClient;
    private final RabbitTemplate rabbitTemplate;
    private final ApplicationEventPublisher evenements;
    private final RendezvousClient rendezvousClient;

    public OrdonnanceService(OrdonnanceRepository repository, DossierClient dossierClient, RabbitTemplate rabbitTemplate,
                             ApplicationEventPublisher evenements, RendezvousClient rendezvousClient) {
        this.repository = repository;
        this.dossierClient = dossierClient;
        this.rabbitTemplate = rabbitTemplate;
        this.evenements = evenements;
        this.rendezvousClient = rendezvousClient;
    }

    @Transactional
    public OrdonnanceResponseDTO creer(OrdonnanceRequestDTO request) {
        // 1) Appel synchrone rendezvous-service : la consultation de l'ordonnance doit venir d'un rendez-vous
        //    de ce patient avec ce médecin (sinon 409). Service en panne : EN_ATTENTE_VERIFICATION.
        if (request.getConsultationId() != null) {
            try {
                verifierRendezVousDeLaConsultation(request);
            } catch (ServiceIndisponibleException e) {
                return saveEnAttente(request);
            }
        }

        // 2) Appel synchrone dossier-service : allergies du patient
        List<String> allergies;
        try {
            allergies = dossierClient.getAllergies(request.getPatientId()).getAllergies();
        } catch (ServiceIndisponibleException e) {
            return saveEnAttente(request);
        }

        // Contrôle des allergies du dossier (dossier-service) : un médicament dont le nom contient
        // une allergie déclarée est refusé (409). medicament-service ne gère que les médicaments
        // sensibles (quotas) : il n'expose pas de contrôle de compatibilité.
        List<String> conflits = conflitsAllergies(request, allergies);
        if (!conflits.isEmpty()) {
            throw new ConflitMedicamentException(conflits);
        }

        Ordonnance o = construire(request);
        o.setStatut(StatutOrdonnance.VALIDEE);
        Ordonnance saved = repository.save(o);

        OrdonnanceCreeeEvent event = new OrdonnanceCreeeEvent(
                saved.getId(), saved.getCode(), saved.getPatientId(), saved.getMedecinId(), saved.getDateEmission()
        );
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, "ordonnance.creee", event);
        } catch (AmqpException e) {
            log.warn("Ordonnance {} enregistrée, mais événement non envoyé : RabbitMQ indisponible",
                    saved.getCode(), e);
        }

        OrdonnanceResponseDTO dto = toDto(saved);
        // Le PDF de l'ordonnance part au patient par e-mail, après le commit et en arrière-plan (OrdonnanceMailService)
        evenements.publishEvent(new OrdonnanceCreeeMail(dto));
        return dto;
    }

    public OrdonnanceResponseDTO findById(Long ordonnanceId) {
        return repository.findById(ordonnanceId).map(this::toDto)
                .orElseThrow(() -> new OrdonnanceNotFoundException(String.valueOf(ordonnanceId)));
    }

    public OrdonnanceResponseDTO findByCode(String code) {
        return repository.findByCode(code).map(this::toDto).orElseThrow(() -> new OrdonnanceNotFoundException(code));
    }

    public List<OrdonnanceResponseDTO> findByPatient(String patientId) {
        return repository.findByPatientId(patientId).stream().map(this::toDto).toList();
    }

    public List<OrdonnanceResponseDTO> findAll() {
        return repository.findAll().stream().map(this::toDto).toList();
    }

    public List<String> findPatientIds(String query) {
        String recherche = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return repository.findAll().stream()
                .map(Ordonnance::getPatientId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .filter(patientId -> recherche.isEmpty()
                        || patientId.toLowerCase(Locale.ROOT).contains(recherche)
                        || ("patient #" + patientId).contains(recherche)
                        || ("patient " + patientId).contains(recherche))
                .sorted()
                .collect(Collectors.toList());
    }

    public List<OrdonnanceResponseDTO> findByMedicamentEtStatut(Long medicamentId, StatutOrdonnance statut) {
        return repository.findByLignesMedicamentIdAndStatut(medicamentId, statut).stream().map(this::toDto).toList();
    }

    @Transactional
    public OrdonnanceResponseDTO modifier(Long ordonnanceId, OrdonnanceRequestDTO request) {
        Ordonnance ordonnance = repository.findById(ordonnanceId)
                .orElseThrow(() -> new OrdonnanceNotFoundException(String.valueOf(ordonnanceId)));
        if (ordonnance.getStatut() == StatutOrdonnance.ANNULEE) {
            throw new OrdonnanceNonAnnulableException("L'ordonnance " + ordonnance.getCode()
                    + " est annulée : elle ne peut plus être modifiée.");
        }

        ordonnance.setPatientId(request.getPatientId());
        ordonnance.setMedecinId(request.getMedecinId());
        ordonnance.setConsultationId(request.getConsultationId());
        ordonnance.getLignes().clear();
        ajouterLignes(ordonnance, request);

        return toDto(repository.save(ordonnance));
    }

    /**
     * Annulation par le médecin prescripteur d'une ordonnance pas encore délivrée.
     * Communication asynchrone : publie OrdonnanceAnnulee (ordonnance.annulee) vers dossier-service et
     * notification-service. Si RabbitMQ est arrêté, l'annulation reste enregistrée.
     */
    @Transactional
    public OrdonnanceResponseDTO annuler(Long ordonnanceId, String medecinId, String motif) {
        Ordonnance o = repository.findById(ordonnanceId)
                .orElseThrow(() -> new OrdonnanceNotFoundException(String.valueOf(ordonnanceId)));
        StatutOrdonnance actuel = statutEffectif(o, LocalDate.now());
        if (actuel == StatutOrdonnance.ANNULEE) {
            throw new OrdonnanceNonAnnulableException("L'ordonnance " + o.getCode() + " est déjà annulée.");
        }
        if (actuel == StatutOrdonnance.EXPIREE) {
            throw new OrdonnanceExpireeException("L'ordonnance " + o.getCode() + " a expiré le "
                    + o.getDateExpiration() + " : elle ne peut plus être annulée.");
        }
        if (actuel == StatutOrdonnance.DELIVREE || actuel == StatutOrdonnance.PARTIELLEMENT_DELIVREE) {
            throw new OrdonnanceNonAnnulableException("L'ordonnance " + o.getCode()
                    + " a déjà été délivrée (même partiellement) : elle ne peut plus être annulée.");
        }
        if (medecinId != null && !medecinId.equals(o.getMedecinId())) {
            throw new OrdonnanceNonAnnulableException("Seul le médecin prescripteur (" + o.getMedecinId()
                    + ") peut annuler l'ordonnance " + o.getCode() + ".");
        }
        o.setStatut(StatutOrdonnance.ANNULEE);
        Ordonnance saved = repository.save(o);

        String motifPropre = motif == null || motif.isBlank() ? null : motif.trim();
        OrdonnanceAnnuleeEvent event = new OrdonnanceAnnuleeEvent(saved.getId(), saved.getCode(), saved.getPatientId(),
                saved.getMedecinId(), motifPropre, LocalDateTime.now());
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING_KEY_ANNULEE, event);
            log.info("Ordonnance {} annulée : événement OrdonnanceAnnulee publié", saved.getCode());
        } catch (AmqpException e) {
            log.warn("Ordonnance {} annulée, mais événement non envoyé : RabbitMQ indisponible", saved.getCode(), e);
        }
        return toDto(saved);
    }

    @Transactional
    public void supprimer(Long ordonnanceId) {
        if (!repository.existsById(ordonnanceId)) {
            throw new OrdonnanceNotFoundException(String.valueOf(ordonnanceId));
        }
        repository.deleteById(ordonnanceId);
    }

    /**
     * Événement vente.sensible.enregistree (medicament-service) : la pharmacie a délivré une quantité
     * d'un médicament de l'ordonnance. On augmente quantiteDelivree de la ligne, puis le statut passe
     * à PARTIELLEMENT_DELIVREE ou DELIVREE quand toutes les lignes sont servies.
     */
    @Transactional
    public void appliquerVente(VenteSensibleEnregistreeEvent vente) {
        if (vente.getOrdonnanceId() == null) {
            return;
        }
        repository.findById(vente.getOrdonnanceId()).ifPresentOrElse(o -> {
            o.getLignes().stream()
                    .filter(l -> l.getMedicamentId() != null && l.getMedicamentId().equals(vente.getMedicamentId()))
                    .findFirst()
                    .ifPresentOrElse(l -> {
                        l.setQuantiteDelivree(Math.min(l.getQuantite(), l.getQuantiteDelivree() + vente.getQuantite()));
                    }, () -> log.warn("Vente reçue pour le médicament {} absent de l'ordonnance {}",
                            vente.getMedicamentId(), o.getCode()));
            boolean toutServi = o.getLignes().stream()
                    .allMatch(l -> l.getQuantiteDelivree() >= l.getQuantite());
            o.setStatut(toutServi ? StatutOrdonnance.DELIVREE : StatutOrdonnance.PARTIELLEMENT_DELIVREE);
            repository.save(o);
            publierStatut(o);
            log.info("Vente appliquée à l'ordonnance {} : statut {}", o.getCode(), o.getStatut());
        }, () -> log.warn("Vente reçue pour une ordonnance inconnue : {}", vente.getOrdonnanceId()));
    }

    @Transactional
    public void marquerDelivree(Long ordonnanceId) {
        repository.findById(ordonnanceId).ifPresent(o -> {
            o.setStatut(StatutOrdonnance.DELIVREE);
            repository.save(o);
            publierStatut(o);
        });
    }

    @Transactional
    public OrdonnanceResponseDTO modifierStatut(Long ordonnanceId, StatutOrdonnance statut) {
        Ordonnance ordonnance = repository.findById(ordonnanceId)
                .orElseThrow(() -> new OrdonnanceNotFoundException(String.valueOf(ordonnanceId)));
        if (ordonnance.getStatut() == StatutOrdonnance.ANNULEE) {
            throw new OrdonnanceNonAnnulableException("L'ordonnance " + ordonnance.getCode()
                    + " a été annulée par le médecin : son état ne peut plus être modifié.");
        }
        if (statut == StatutOrdonnance.ANNULEE) {
            throw new OrdonnanceNonAnnulableException("Seul le médecin prescripteur annule une ordonnance"
                    + " (action « Annuler l'ordonnance »).");
        }
        if (statut == StatutOrdonnance.EXPIREE) {
            throw new OrdonnanceExpireeException("L'expiration est automatique : l'ordonnance " + ordonnance.getCode()
                    + " passera « Expirée » d'elle-même après le " + ordonnance.getDateExpiration() + ".");
        }
        if (statutEffectif(ordonnance, LocalDate.now()) == StatutOrdonnance.EXPIREE) {
            throw new OrdonnanceExpireeException("L'ordonnance " + ordonnance.getCode() + " a expiré le "
                    + ordonnance.getDateExpiration() + " : son état ne peut plus être modifié.");
        }
        if (ordonnance.isStatutModifieParPharmacien()) {
            throw new StatutOrdonnanceVerrouilleeException(ordonnance.getCode());
        }
        ordonnance.setStatut(statut);
        ordonnance.setStatutModifieParPharmacien(true);
        Ordonnance saved = repository.save(ordonnance);
        publierStatut(saved);
        return toDto(saved);
    }

    /**
     * Communication asynchrone vers dossier-service : le nouveau statut de l'ordonnance (validée par la pharmacie,
     * délivrée…). Si RabbitMQ est arrêté, le changement de statut reste enregistré.
     */
    private void publierStatut(Ordonnance o) {
        OrdonnanceStatutModifieEvent event = new OrdonnanceStatutModifieEvent(
                o.getId(), o.getCode(), o.getPatientId(), o.getMedecinId(), o.getStatut().name(), LocalDateTime.now());
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING_KEY_STATUT_MODIFIE, event);
            log.info("Statut de l'ordonnance {} publié : {}", o.getCode(), o.getStatut());
        } catch (AmqpException e) {
            log.warn("Statut de l'ordonnance {} enregistré, mais événement non envoyé : RabbitMQ indisponible",
                    o.getCode(), e);
        }
    }

    private void verifierRendezVousDeLaConsultation(OrdonnanceRequestDTO request) {
        Long consultationId = request.getConsultationId();
        RendezVousDTO rdv = rendezvousClient.getRendezVousParConsultation(consultationId);
        if (rdv == null || !java.util.Objects.equals(request.getPatientId(), rdv.getPatientId())) {
            throw new RendezVousInvalideException("Le rendez-vous de la consultation " + consultationId
                    + " ne concerne pas le patient " + request.getPatientId() + " : ordonnance refusée");
        }
        if (request.getMedecinId() != null && !request.getMedecinId().equals(rdv.getProfessionnelId())) {
            throw new RendezVousInvalideException("Le rendez-vous de la consultation " + consultationId
                    + " a eu lieu avec " + rdv.getProfessionnelId() + ", pas avec " + request.getMedecinId()
                    + " : ordonnance refusée");
        }
        log.info("Consultation {} vérifiée : rendez-vous {} ({}) du patient {} avec {}",
                consultationId, rdv.getId(), rdv.getStatut(), rdv.getPatientId(), rdv.getProfessionnelId());
    }

    private OrdonnanceResponseDTO saveEnAttente(OrdonnanceRequestDTO request) {
        Ordonnance o = construire(request);
        o.setStatut(StatutOrdonnance.EN_ATTENTE_VERIFICATION);
        return toDto(repository.save(o));
    }

    private Ordonnance construire(OrdonnanceRequestDTO request) {
        Ordonnance o = new Ordonnance();
        o.setCode(prochainCode());
        o.setPatientId(request.getPatientId());
        o.setMedecinId(request.getMedecinId());
        o.setConsultationId(request.getConsultationId());
        o.setDateEmission(LocalDate.now());
        o.setDateExpiration(LocalDate.now().plusMonths(3));

        ajouterLignes(o, request);
        return o;
    }

    private List<String> conflitsAllergies(OrdonnanceRequestDTO request, List<String> allergies) {
        if (allergies == null || allergies.isEmpty() || request.getLignes() == null) {
            return List.of();
        }
        return request.getLignes().stream()
                .filter(l -> l.getNomMedicament() != null)
                .filter(l -> allergies.stream()
                        .filter(a -> a != null && !a.isBlank())
                        .anyMatch(a -> normaliser(l.getNomMedicament()).contains(normaliser(a))))
                .map(l -> l.getNomMedicament() + " : allergie déclarée dans le dossier du patient")
                .toList();
    }

    private static final java.util.Set<StatutOrdonnance> UTILISABLES = java.util.EnumSet.of(
            StatutOrdonnance.EN_ATTENTE_VERIFICATION, StatutOrdonnance.VALIDEE, StatutOrdonnance.PARTIELLEMENT_DELIVREE);

    /** Statut réel : une ordonnance encore utilisable dont la date d'expiration est dépassée est EXPIREE. */
    static StatutOrdonnance statutEffectif(Ordonnance o, LocalDate aujourdhui) {
        if (o.getDateExpiration() != null && o.getDateExpiration().isBefore(aujourdhui)
                && UTILISABLES.contains(o.getStatut())) {
            return StatutOrdonnance.EXPIREE;
        }
        return o.getStatut();
    }

    /** « Pénicilline » = « penicilline » : minuscules, sans accents ni espaces superflus. */
    static String normaliser(String texte) {
        String sansAccents = java.text.Normalizer.normalize(texte.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return sansAccents.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /**
     * Ordonnances périmées : celles dont la date d'expiration est passée et qui sont encore utilisables
     * (en attente, validées, partiellement délivrées) passent EXPIREE ; le statut est publié pour dossier-service.
     */
    @Transactional
    public int expirerOrdonnances(LocalDate aujourdhui) {
        List<Ordonnance> perimees = repository.findByStatutInAndDateExpirationBefore(UTILISABLES, aujourdhui);
        for (Ordonnance o : perimees) {
            o.setStatut(StatutOrdonnance.EXPIREE);
            repository.save(o);
            publierStatut(o);
        }
        if (!perimees.isEmpty()) log.info("{} ordonnance(s) passée(s) EXPIREE", perimees.size());
        return perimees.size();
    }

    private String prochainCode() {
        String annee = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy"));
        long numero = repository.count() + 1;
        String code = String.format(Locale.ROOT, "ORD-%s-%04d", annee, numero);
        while (repository.existsByCode(code)) {
            numero++;
            code = String.format(Locale.ROOT, "ORD-%s-%04d", annee, numero);
        }
        return code;
    }

    private void ajouterLignes(Ordonnance o, OrdonnanceRequestDTO request) {
        for (LigneOrdonnanceDTO l : request.getLignes()) {
            LigneOrdonnance ligne = new LigneOrdonnance();
            ligne.setMedicamentId(l.getMedicamentId());
            ligne.setNomMedicament(l.getNomMedicament());
            ligne.setPosologie(l.getPosologie());
            ligne.setDureeJours(l.getDureeJours());
            ligne.setQuantite(l.getQuantite());
            ligne.setQuantiteDelivree(0);
            ligne.setOrdonnance(o);
            o.getLignes().add(ligne);
        }
    }

    private OrdonnanceResponseDTO toDto(Ordonnance o) {
        OrdonnanceResponseDTO dto = new OrdonnanceResponseDTO();
        dto.setId(o.getId());
        dto.setCode(o.getCode());
        dto.setPatientId(o.getPatientId());
        dto.setMedecinId(o.getMedecinId());
        // date dépassée = EXPIREE tout de suite, même avant le passage de la tâche de nuit
        dto.setStatut(statutEffectif(o, LocalDate.now()).name());

        // Format ISO (2026-11-28) : lu comme LocalDate par soin-domicile-service
        dto.setDateEmission(o.getDateEmission().toString());
        dto.setDateExpiration(o.getDateExpiration().toString());
        dto.setStatutModifieParPharmacien(o.isStatutModifieParPharmacien());

        List<LigneOrdonnanceResponseDTO> lignesDto = o.getLignes().stream().map(l -> {
            LigneOrdonnanceResponseDTO lDto = new LigneOrdonnanceResponseDTO();
            lDto.setId(l.getId());
            lDto.setMedicamentId(l.getMedicamentId());
            lDto.setNomMedicament(l.getNomMedicament());
            lDto.setPosologie(l.getPosologie());
            lDto.setDureeJours(l.getDureeJours());
            lDto.setQuantite(l.getQuantite());
            lDto.setQuantiteDelivree(l.getQuantiteDelivree());
            return lDto;
        }).toList();

        dto.setLignes(lignesDto);
        return dto;
    }
}