package tn.esprit.medivault.ordonnance.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Utilisateur lu dans user-service (GET /api/utilisateurs/{id}) : nom et e-mail du patient ou du médecin. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UtilisateurDTO(String id, String nom, String prenom, String email) {

    public String nomComplet() {
        String complet = ((prenom == null ? "" : prenom) + " " + (nom == null ? "" : nom)).trim();
        return complet.isEmpty() ? id : complet;
    }
}
