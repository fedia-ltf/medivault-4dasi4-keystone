package tn.esprit.medivault.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tn.esprit.medivault.user.entities.Role;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

/**
 * Création d'un compte. Les champs professionnels sont obligatoires selon le rôle
 * (contrôlés dans le service). Pour un PATIENT, adresse et ville (facultatives) sont celles du domicile.
 */
public record UtilisateurRequest(
        // mêmes règles que l'inscription (voir AuthDtos)
        @NotBlank(message = "le nom est obligatoire") @Size(min = 2, max = 60, message = "le nom fait de 2 à 60 caractères")
        @Pattern(regexp = AuthDtos.LETTRES, message = AuthDtos.MESSAGE_LETTRES) String nom,
        @NotBlank(message = "le prénom est obligatoire") @Size(min = 2, max = 60, message = "le prénom fait de 2 à 60 caractères")
        @Pattern(regexp = AuthDtos.LETTRES, message = AuthDtos.MESSAGE_LETTRES) String prenom,
        @NotBlank(message = "l'email est obligatoire") @Email(message = AuthDtos.MESSAGE_EMAIL)
        @Pattern(regexp = AuthDtos.EMAIL, message = AuthDtos.MESSAGE_EMAIL) String email,
        @Pattern(regexp = "^\\+?[0-9 ]{8,15}$", message = "téléphone invalide") String telephone,
        @Schema(description = "Mot de passe initial (utilisé seulement si Keycloak est activé)")
        @Size(min = 8, max = 72, message = "8 à 72 caractères")
        @Pattern(regexp = AuthDtos.MOT_DE_PASSE, message = AuthDtos.MESSAGE_MOT_DE_PASSE) String motDePasse,
        @NotNull(message = "le rôle est obligatoire") Role role,
        String nomEtablissement,
        String numeroAgrement,
        String adresse,
        String ville,
        List<DayOfWeek> joursTravail,
        @Schema(type = "string", example = "08:00") LocalTime heureDebut,
        @Schema(type = "string", example = "17:00") LocalTime heureFin
) {
}
