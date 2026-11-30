package tn.esprit.medivault.dossier.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Réponse de user-service : GET /api/utilisateurs/{id}.
 * dossier-service n'utilise que l'identité, le rôle et l'état du compte (les autres champs sont ignorés).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UtilisateurResponse(String id, String nom, String prenom, String role, boolean actif) {
}
