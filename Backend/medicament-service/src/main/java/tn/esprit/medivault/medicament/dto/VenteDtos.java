package tn.esprit.medivault.medicament.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tn.esprit.medivault.medicament.entities.VenteSensible;

import java.time.LocalDateTime;
import java.time.YearMonth;

public final class VenteDtos {

    private VenteDtos() {
    }

    // Ce que le pharmacien (ou soin-domicile pour une injection) envoie pour déclarer une vente.
    // Le patient n'est pas demandé : il vient de l'ordonnance.
    public record Requete(
            @NotBlank(message = "La pharmacie est obligatoire") String pharmacieId,
            // format des codes d'ordonnance-service : ORD-année-numéro, ex. ORD-2026-0001 (espaces autour tolérés)
            @NotBlank(message = "Le code de l'ordonnance est obligatoire")
            @Pattern(regexp = "^\\s*(?i)ORD-\\d{4}-\\d{4}\\s*$", message = "Format attendu : ORD-2026-0001") String ordonnanceCode,
            @NotNull(message = "Le médicament est obligatoire") Long medicamentId,
            @Min(value = 1, message = "La quantité doit être d'au moins 1")
            @Max(value = 1000, message = "Au plus 1000 boîtes par vente") int quantite) {
    }

    public record Reponse(Long id, String pharmacieId, Long medicamentId, String medicamentNom, YearMonth mois,
                          String patientId, Long ordonnanceId, String ordonnanceCode, int quantite, LocalDateTime date) {

        public static Reponse de(VenteSensible v) {
            var a = v.getAttribution();
            return new Reponse(v.getId(), a.getPharmacieId(), a.getMedicament().getId(), a.getMedicament().getNomCommercial(),
                    a.getMois(), v.getPatientId(), v.getOrdonnanceId(), v.getOrdonnanceCode(), v.getQuantite(), v.getDate());
        }
    }
}