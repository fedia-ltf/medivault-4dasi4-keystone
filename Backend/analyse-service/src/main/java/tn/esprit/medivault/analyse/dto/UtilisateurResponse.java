package tn.esprit.medivault.analyse.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Réponse de user-service : GET /api/utilisateurs/{id}.
 * analyse-service n'utilise que le rôle et l'état du compte (les autres champs sont ignorés).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UtilisateurResponse(String id, String nom, String role, boolean actif) {
}
