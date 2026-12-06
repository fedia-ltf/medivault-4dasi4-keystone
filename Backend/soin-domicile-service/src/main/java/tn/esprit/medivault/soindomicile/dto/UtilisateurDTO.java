package tn.esprit.medivault.soindomicile.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Compte user-service (patient, pharmacie ou médecin) : ce qu'il faut pour la fiche de soin. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UtilisateurDTO(String id, String nom, String prenom, String email, String telephone,
                             String nomEtablissement, String adresse, String ville) {

    /** « Ahmed Ben Ali », ou null si le compte n'a pas de nom. */
    public String nomComplet() {
        String n = ((prenom == null ? "" : prenom) + " " + (nom == null ? "" : nom)).trim();
        return n.isEmpty() ? null : n;
    }
}
