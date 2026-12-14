package tn.esprit.medivault.medicament.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import tn.esprit.medivault.medicament.entities.Categorie;
import tn.esprit.medivault.medicament.entities.LigneSimulation;
import tn.esprit.medivault.medicament.entities.Simulation;
import tn.esprit.medivault.medicament.entities.StatutSimulation;
import tn.esprit.medivault.medicament.entities.TypeScenario;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

// Ce que le simulateur de crise reçoit et renvoie (POST /api/simulations ...)
public final class SimulationDtos {

    private SimulationDtos() {
    }

    @Schema(description = "Scénario à simuler. HAUSSE_DEMANDE et BAISSE_STOCK : pourcentage (1 à 300 / 1 à 90). "
            + "FERMETURE_PHARMACIE : pharmacieId. medicamentId ou categorie : limiter à un médicament ou une catégorie.")
    public record Requete(
            @NotNull(message = "Le type de scénario est obligatoire") TypeScenario type,
            @Min(value = 1, message = "Le pourcentage doit être d'au moins 1 %") @Max(value = 300, message = "Le pourcentage est limité à 300 %") Integer pourcentage,
            Long medicamentId,
            Categorie categorie,
            String pharmacieId) {
    }

    public record Ligne(Long attributionId, String pharmacieId, Long medicamentId, String medicamentNom, int quotaActuel,
                        int vendu, int demandePrevue, int quotaPropose, int variation, int manqueAvant, int manqueApres,
                        boolean fermee) {
        static Ligne de(LigneSimulation l) {
            return new Ligne(l.getAttributionId(), l.getPharmacieId(), l.getMedicamentId(), l.getMedicamentNom(), l.getQuotaActuel(),
                    l.getVendu(), l.getDemandePrevue(), l.getQuotaPropose(), l.getQuotaPropose() - l.getQuotaActuel(),
                    l.manqueAvant(), l.manqueApres(), l.isFermee());
        }
    }

    public record Resume(Long id, TypeScenario type, String description, String pharmacieId, YearMonth mois, StatutSimulation statut, String origine,
                         LocalDateTime dateCreation, String creePar, LocalDateTime dateDecision, String decidePar,
                         int quotaTotal, int demandeTotale, int ruptureAvant, int ruptureApres, int manqueAvant, int manqueApres,
                         int quotasModifies) {
        public static Resume de(Simulation s) {
            int modifies = (int) s.getLignes().stream().filter(l -> l.getQuotaPropose() != l.getQuotaActuel()).count();
            return new Resume(s.getId(), s.getType(), s.getDescription(), s.getPharmacieId(), s.getMois(), s.getStatut(), s.getOrigine(),
                    s.getDateCreation(), s.getCreePar(), s.getDateDecision(), s.getDecidePar(), s.getQuotaTotal(), s.getDemandeTotale(),
                    s.getRuptureAvant(), s.getRuptureApres(), s.getManqueAvant(), s.getManqueApres(), modifies);
        }
    }

    public record Detail(Resume resume, List<String> remarques, List<Ligne> lignes) {
        public static Detail de(Simulation s) {
            List<String> remarques = s.getRemarques() == null || s.getRemarques().isBlank() ? List.of()
                    : Arrays.stream(s.getRemarques().split("\n")).filter(r -> !r.isBlank()).toList();
            return new Detail(Resume.de(s), remarques, s.getLignes().stream().map(Ligne::de).toList());
        }
    }

    @Schema(description = "Nombre de simulations en attente de décision (pastille du bouton du simulateur)")
    public record EnAttente(long enAttente) {
    }
}
