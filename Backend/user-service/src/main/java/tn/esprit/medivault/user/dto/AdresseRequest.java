package tn.esprit.medivault.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Adresse du domicile d'un patient (PATCH /api/utilisateurs/{id}/adresse). */
public record AdresseRequest(
        @NotBlank(message = "l'adresse est obligatoire") @Size(max = 200) String adresse,
        @Size(max = 80) String ville) {
}
