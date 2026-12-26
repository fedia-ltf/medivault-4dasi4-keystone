package tn.esprit.medivault.notification.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record UtilisateurSummaryResponse(
        String id,
        String nom,
        String prenom,
        String email,
        String telephone,
        String role,
        boolean actif,
        String nomEtablissement
) {

    public UtilisateurSummaryResponse(String id, String nom, String prenom, String email, String role, boolean actif) {
        this(id, nom, prenom, email, null, role, actif, null);
    }

    public UtilisateurSummaryResponse(
            String id, String nom, String prenom, String email, String role, boolean actif, String nomEtablissement) {
        this(id, nom, prenom, email, null, role, actif, nomEtablissement);
    }

    public String nomComplet() {
        String p = prenom == null ? "" : prenom.trim();
        String n = nom == null ? "" : nom.trim();
        String full = (p + " " + n).trim();
        return full.isEmpty() ? id : full;
    }
}
