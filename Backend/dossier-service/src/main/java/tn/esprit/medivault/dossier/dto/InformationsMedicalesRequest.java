package tn.esprit.medivault.dossier.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tn.esprit.medivault.dossier.entities.GroupeSanguin;

import java.util.List;

/**
 * Le médecin renseigne le groupe sanguin, les allergies et les antécédents du patient.
 * Les allergies sont lues par ordonnance-service (OpenFeign) avant chaque ordonnance.
 */
public record InformationsMedicalesRequest(
        @NotBlank(message = "L'identifiant du médecin est obligatoire")
        String medecinId,

        GroupeSanguin groupeSanguin,

        List<@Size(max = 100, message = "Une allergie fait au plus 100 caractères") String> allergies,

        @Size(max = 2000, message = "Les antécédents font au plus 2000 caractères")
        String antecedents
) {}
