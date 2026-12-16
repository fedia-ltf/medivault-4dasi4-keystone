package tn.esprit.medivault.medicament.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.medivault.medicament.dto.SimulationDtos;
import tn.esprit.medivault.medicament.entities.Attribution;
import tn.esprit.medivault.medicament.entities.LigneSimulation;
import tn.esprit.medivault.medicament.entities.MedicamentSensible;
import tn.esprit.medivault.medicament.entities.Simulation;
import tn.esprit.medivault.medicament.entities.StatutSimulation;
import tn.esprit.medivault.medicament.entities.TypeScenario;
import tn.esprit.medivault.medicament.events.QuotaRedistribue;
import tn.esprit.medivault.medicament.exceptions.ConflitException;
import tn.esprit.medivault.medicament.exceptions.RessourceIntrouvableException;
import tn.esprit.medivault.medicament.exceptions.ServiceIndisponibleException;
import tn.esprit.medivault.medicament.repositories.AttributionRepository;
import tn.esprit.medivault.medicament.repositories.MedicamentSensibleRepository;
import tn.esprit.medivault.medicament.repositories.SimulationRepository;
import tn.esprit.medivault.medicament.simulation.Redistribution;
import tn.esprit.medivault.medicament.verification.VerificationExterne;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// SIMULATEUR DE CRISE + REDISTRIBUTION DES QUOTAS (administrateur).
//   1. simuler()   : calcule le scénario sur les quotas du mois, SANS rien modifier (statut PROPOSEE) ;
//   2. approuver() : applique les quotas proposés et prévient chaque pharmacie (RabbitMQ -> notification-service) ;
//      rejeter()   : écarte la proposition.
// Communications utilisées :
//   - user-service (Feign)       : les pharmacies désactivées sont traitées comme fermées ;
//   - ordonnance-service (Feign) : boîtes déjà prescrites et pas encore délivrées (demande qui arrive) ;
//   - RabbitMQ (consommé)        : une pharmacie désactivée dans user-service -> proposition automatique ;
//   - RabbitMQ (publié)          : quota.redistribue, un message par pharmacie dont le quota change.
@Service
@RequiredArgsConstructor
@Slf4j
public class SimulationService {

    public static final String ORIGINE_ADMIN = "ADMIN";
    public static final String ORIGINE_AUTOMATIQUE = "AUTOMATIQUE";

    private final SimulationRepository simulations;
    private final AttributionRepository attributions;
    private final MedicamentSensibleRepository medicaments;
    private final VerificationExterne verification;
    private final ApplicationEventPublisher evenements;
    private final Clock clock;

    // ------------------------------------------------------------------ simuler

    @Transactional
    public SimulationDtos.Detail simuler(SimulationDtos.Requete r, String admin) {
        return SimulationDtos.Detail.de(calculer(r, ORIGINE_ADMIN, admin));
    }

    // Appelé par le listener RabbitMQ quand un compte de pharmacie est désactivé dans user-service.
    // Rien n'est proposé si la pharmacie n'a aucun quota ce mois-ci, ou si une proposition attend déjà.
    @Transactional
    public Optional<Simulation> proposerFermeture(String pharmacieId, String nom) {
        YearMonth mois = YearMonth.now(clock);
        boolean aDesQuotas = attributions.findByMois(mois).stream().anyMatch(a -> a.getPharmacieId().equals(pharmacieId));
        if (!aDesQuotas || simulations.existsByTypeAndPharmacieIdAndMoisAndStatut(
                TypeScenario.FERMETURE_PHARMACIE, pharmacieId, mois, StatutSimulation.PROPOSEE)) {
            return Optional.empty();
        }
        Simulation s = calculer(new SimulationDtos.Requete(TypeScenario.FERMETURE_PHARMACIE, null, null, null, pharmacieId),
                ORIGINE_AUTOMATIQUE, "user-service");
        if (nom != null && !nom.isBlank()) {
            s.setDescription(s.getDescription() + " — compte « " + nom.trim() + " » désactivé");
        }
        log.info("Simulation {} proposée automatiquement : pharmacie {} désactivée", s.getId(), pharmacieId);
        return Optional.of(s);
    }

    private Simulation calculer(SimulationDtos.Requete r, String origine, String auteur) {
        verifier(r);
        YearMonth mois = YearMonth.now(clock);
        LocalDate aujourdhui = LocalDate.now(clock);
        int hausse = r.type() == TypeScenario.HAUSSE_DEMANDE ? r.pourcentage() : 0;
        int baisse = r.type() == TypeScenario.BAISSE_STOCK ? r.pourcentage() : 0;
        String pharmacieFermee = r.type() == TypeScenario.FERMETURE_PHARMACIE ? r.pharmacieId().trim() : null;

        // les médicaments retirés du marché ne comptent plus (leurs quotas sont suspendus)
        Specification<Attribution> critere = (a, q, cb) -> cb.and(cb.equal(a.get("mois"), mois),
                cb.isFalse(a.get("medicament").get("retire")));
        if (r.medicamentId() != null) {
            critere = critere.and((a, q, cb) -> cb.equal(a.get("medicament").get("id"), r.medicamentId()));
        }
        if (r.categorie() != null) {
            critere = critere.and((a, q, cb) -> cb.equal(a.get("medicament").get("categorie"), r.categorie()));
        }
        List<Attribution> quotas = attributions.findAll(critere, Sort.by("medicament.nomCommercial", "pharmacieId"));
        if (pharmacieFermee != null && quotas.stream().noneMatch(a -> a.getPharmacieId().equals(pharmacieFermee))) {
            throw new ConflitException("Cette pharmacie n'a aucun quota ce mois-ci : rien à redistribuer.");
        }
        if (quotas.isEmpty()) {
            throw new ConflitException("Aucun quota attribué ce mois-ci pour ce périmètre : rien à simuler.");
        }

        List<String> remarques = new ArrayList<>();
        Map<String, Boolean> fermees = pharmaciesFermees(quotas, pharmacieFermee, remarques);

        Simulation s = Simulation.builder()
                .type(r.type()).mois(mois).pourcentage(r.pourcentage()).medicamentId(r.medicamentId()).categorie(r.categorie())
                .pharmacieId(pharmacieFermee).description(description(r)).origine(origine).creePar(auteur)
                .dateCreation(LocalDateTime.now(clock)).build();

        // Un calcul par médicament : le stock d'un médicament ne peut pas servir pour un autre
        Map<Long, List<Attribution>> parMedicament = new LinkedHashMap<>();
        for (Attribution a : quotas) {
            parMedicament.computeIfAbsent(a.getMedicament().getId(), k -> new ArrayList<>()).add(a);
        }
        for (List<Attribution> groupe : parMedicament.values()) {
            simulerMedicament(s, groupe.get(0).getMedicament(), groupe, fermees, hausse, baisse, aujourdhui, remarques);
        }

        for (LigneSimulation l : s.getLignes()) {
            s.setQuotaTotal(s.getQuotaTotal() + l.getQuotaActuel());
            s.setDemandeTotale(s.getDemandeTotale() + l.getDemandePrevue());
            s.setManqueAvant(s.getManqueAvant() + l.manqueAvant());
            s.setManqueApres(s.getManqueApres() + l.manqueApres());
            if (!l.isFermee() && l.manqueAvant() > 0) s.setRuptureAvant(s.getRuptureAvant() + 1);
            if (!l.isFermee() && l.manqueApres() > 0) s.setRuptureApres(s.getRuptureApres() + 1);
        }
        if (s.getManqueAvant() == 0) {
            remarques.add(0, "Aucune pharmacie ne manque dans ce scénario : les quotas actuels suffisent.");
        } else if (s.getManqueApres() > 0) {
            remarques.add(0, "Le stock ne suffit pas pour tout le monde : il manquera encore " + s.getManqueApres()
                    + " boîte(s) après redistribution. Prévoir un réapprovisionnement.");
        }
        s.setRemarques(String.join("\n", remarques));
        return simulations.save(s);
    }

    private void simulerMedicament(Simulation s, MedicamentSensible m, List<Attribution> quotas, Map<String, Boolean> fermees,
                                   int hausse, int baisse, LocalDate aujourdhui, List<String> remarques) {
        int jour = aujourdhui.getDayOfMonth();
        int joursMois = aujourdhui.lengthOfMonth();
        List<Redistribution.Entree> entrees = new ArrayList<>();
        int stockActuel = 0;
        int demandeDesFermees = 0;
        int demandeDesOuvertes = 0;
        int[] demandes = new int[quotas.size()];
        for (int i = 0; i < quotas.size(); i++) {
            Attribution a = quotas.get(i);
            demandes[i] = Redistribution.demandePrevue(a.getQuantiteAttribuee(), a.getQuantiteVendue(), jour, joursMois, hausse);
            stockActuel += a.getQuantiteAttribuee();
            if (fermees.getOrDefault(a.getPharmacieId(), false)) {
                demandeDesFermees += Math.max(0, demandes[i] - a.getQuantiteVendue());
            } else {
                demandeDesOuvertes += demandes[i];
            }
        }
        // Les patients d'une pharmacie fermée vont dans les autres : sa demande restante leur est ajoutée
        int[] reportee = new int[quotas.size()];
        if (demandeDesFermees > 0 && demandeDesOuvertes > 0) {
            int[] poids = new int[quotas.size()];
            for (int i = 0; i < quotas.size(); i++) {
                poids[i] = fermees.getOrDefault(quotas.get(i).getPharmacieId(), false) ? 0 : Math.max(1, demandes[i]);
            }
            reportee = Redistribution.partager(poids, demandeDesFermees);
        } else if (demandeDesFermees > 0) {
            remarques.add(m.getNomCommercial() + " : aucune autre pharmacie n'a de quota pour reprendre les patients.");
        }
        for (int i = 0; i < quotas.size(); i++) {
            Attribution a = quotas.get(i);
            boolean fermee = fermees.getOrDefault(a.getPharmacieId(), false);
            int demande = fermee ? a.getQuantiteVendue() : demandes[i] + reportee[i];
            demandes[i] = demande;
            entrees.add(new Redistribution.Entree(a.getQuantiteAttribuee(), a.getQuantiteVendue(), demande, fermee));
        }
        int stock = baisse > 0 ? (int) Math.floor(stockActuel * (100 - baisse) / 100.0) : stockActuel;
        int[] proposes = Redistribution.redistribuer(entrees, stock);
        for (int i = 0; i < quotas.size(); i++) {
            Attribution a = quotas.get(i);
            s.ajouter(LigneSimulation.builder()
                    .attributionId(a.getId()).pharmacieId(a.getPharmacieId()).medicamentId(m.getId()).medicamentNom(m.getNomCommercial())
                    .quotaActuel(a.getQuantiteAttribuee()).vendu(a.getQuantiteVendue()).demandePrevue(demandes[i])
                    .quotaPropose(proposes[i]).fermee(entrees.get(i).fermee()).build());
        }
        // ordonnance-service : ce qui est déjà prescrit et pas encore délivré
        Optional<Integer> prescrites = verification.boitesPrescritesEnAttente(m.getId());
        if (prescrites.isEmpty()) {
            remarques.add(m.getNomCommercial() + " : ordonnance-service ne répond pas, ordonnances en attente non comptées.");
        } else if (prescrites.get() > 0) {
            int resteTotal = quotas.stream().mapToInt(a -> Math.max(0, a.getQuantiteAttribuee() - a.getQuantiteVendue())).sum();
            remarques.add(m.getNomCommercial() + " : " + prescrites.get() + " boîte(s) déjà prescrite(s) sur des ordonnances validées"
                    + (prescrites.get() > resteTotal ? ", plus que le reste des quotas (" + resteTotal + ") : risque de rupture." : "."));
        }
    }

    // Les pharmacies fermées : celle du scénario + celles dont le compte est désactivé (user-service, Feign)
    private Map<String, Boolean> pharmaciesFermees(List<Attribution> quotas, String pharmacieFermee, List<String> remarques) {
        Map<String, Boolean> fermees = new HashMap<>();
        boolean panne = false;
        for (String id : quotas.stream().map(Attribution::getPharmacieId).distinct().toList()) {
            boolean fermee = id.equals(pharmacieFermee);
            if (!fermee && !panne) {
                try {
                    fermee = !verification.pharmacieActive(id);
                    if (fermee) remarques.add("La pharmacie " + id + " est désactivée dans user-service : traitée comme fermée.");
                } catch (ServiceIndisponibleException e) {
                    panne = true;
                    remarques.add("user-service ne répond pas : toutes les pharmacies sont supposées ouvertes.");
                }
            }
            fermees.put(id, fermee);
        }
        return fermees;
    }

    private void verifier(SimulationDtos.Requete r) {
        if (r.type() == TypeScenario.HAUSSE_DEMANDE && r.pourcentage() == null) {
            throw new ConflitException("Indiquez de combien la demande augmente (en %).");
        }
        if (r.type() == TypeScenario.BAISSE_STOCK && (r.pourcentage() == null || r.pourcentage() > 90)) {
            throw new ConflitException("Indiquez la baisse du stock, entre 1 et 90 %.");
        }
        if (r.type() == TypeScenario.FERMETURE_PHARMACIE && (r.pharmacieId() == null || r.pharmacieId().isBlank())) {
            throw new ConflitException("Choisissez la pharmacie qui ferme.");
        }
        if (r.medicamentId() != null && !medicaments.existsById(r.medicamentId())) {
            throw new RessourceIntrouvableException("Médicament sensible introuvable : " + r.medicamentId());
        }
    }

    private String description(SimulationDtos.Requete r) {
        String perimetre = r.medicamentId() != null
                ? medicaments.findById(r.medicamentId()).map(MedicamentSensible::getNomCommercial).orElse("#" + r.medicamentId())
                : r.categorie() != null ? libelle(r.categorie().name()) : "tous les médicaments sensibles";
        return switch (r.type()) {
            case HAUSSE_DEMANDE -> "Hausse de la demande de " + r.pourcentage() + " % (" + perimetre + ")";
            case BAISSE_STOCK -> "Baisse du stock de " + r.pourcentage() + " % (" + perimetre + ")";
            case FERMETURE_PHARMACIE -> "Fermeture : " + r.pharmacieId().trim() + " (" + perimetre + ")";
        };
    }

    private static String libelle(String categorie) {
        return switch (categorie) {
            case "STUPEFIANT" -> "stupéfiants";
            case "PSYCHOTROPE" -> "psychotropes";
            case "ABORTIF" -> "abortifs";
            default -> categorie.toLowerCase();
        };
    }

    // ------------------------------------------------------------------ lire

    @Transactional(readOnly = true)
    public List<SimulationDtos.Resume> lister() {
        return simulations.findAllByOrderByDateCreationDesc().stream().map(SimulationDtos.Resume::de).toList();
    }

    @Transactional(readOnly = true)
    public SimulationDtos.Detail obtenir(Long id) {
        return SimulationDtos.Detail.de(charger(id));
    }

    @Transactional(readOnly = true)
    public SimulationDtos.EnAttente enAttente() {
        return new SimulationDtos.EnAttente(simulations.countByStatut(StatutSimulation.PROPOSEE));
    }

    // ------------------------------------------------------------------ décider

    // Applique les quotas proposés. Jamais sous ce qui est déjà vendu (des ventes ont pu arriver depuis le calcul).
    @Transactional
    public SimulationDtos.Detail approuver(Long id, String admin) {
        Simulation s = chargerEnAttente(id);
        if (!s.getMois().equals(YearMonth.now(clock))) {
            throw new ConflitException("Cette simulation concerne " + s.getMois() + " : elle est périmée, relancez-la pour le mois en cours.");
        }
        LocalDateTime maintenant = LocalDateTime.now(clock);
        int modifies = 0;
        for (LigneSimulation l : s.getLignes()) {
            Attribution a = attributions.findById(l.getAttributionId()).orElse(null);
            if (a == null) {
                continue;   // quota supprimé entre-temps
            }
            int ancien = a.getQuantiteAttribuee();
            int nouveau = Math.max(l.getQuotaPropose(), a.getQuantiteVendue());
            if (nouveau == ancien) {
                continue;
            }
            a.setQuantiteAttribuee(nouveau);
            modifies++;
            evenements.publishEvent(new QuotaRedistribue(s.getId(), a.getPharmacieId(), l.getMedicamentId(), l.getMedicamentNom(),
                    ancien, nouveau, s.getDescription(), maintenant));
        }
        s.setStatut(StatutSimulation.APPROUVEE);
        s.setDecidePar(admin);
        s.setDateDecision(maintenant);
        log.info("Simulation {} approuvée par {} : {} quota(s) modifié(s)", id, admin, modifies);
        return SimulationDtos.Detail.de(s);
    }

    @Transactional
    public SimulationDtos.Detail rejeter(Long id, String admin) {
        Simulation s = chargerEnAttente(id);
        s.setStatut(StatutSimulation.REJETEE);
        s.setDecidePar(admin);
        s.setDateDecision(LocalDateTime.now(clock));
        return SimulationDtos.Detail.de(s);
    }

    private Simulation chargerEnAttente(Long id) {
        Simulation s = charger(id);
        if (s.getStatut() != StatutSimulation.PROPOSEE) {
            throw new ConflitException("Cette simulation a déjà été " + (s.getStatut() == StatutSimulation.APPROUVEE ? "approuvée." : "rejetée."));
        }
        return s;
    }

    private Simulation charger(Long id) {
        return simulations.findById(id).orElseThrow(() -> new RessourceIntrouvableException("Simulation introuvable : " + id));
    }
}
