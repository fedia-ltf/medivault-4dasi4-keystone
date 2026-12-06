package tn.esprit.medivault.notification.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record UtilisateurSummaryResponse(
        String id,
        String nom,
        String prenom,
        String email,
        String role,
        boolean actif
) {
}
