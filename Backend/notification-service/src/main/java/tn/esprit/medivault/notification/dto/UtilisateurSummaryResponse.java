package tn.esprit.medivault.notification.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record UtilisateurSummaryResponse(
        String id,
        String nom,
        String prenom,
        String email,
        String role,
        boolean actif,
        String nomEtablissement
) {

    public UtilisateurSummaryResponse(String id, String nom, String prenom, String email, String role, boolean actif) {
        this(id, nom, prenom, email, role, actif, null);
    }
}
