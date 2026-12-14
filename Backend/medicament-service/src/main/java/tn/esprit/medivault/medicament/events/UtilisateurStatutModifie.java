package tn.esprit.medivault.medicament.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// Événement CONSOMMÉ (clé utilisateur.statut.modifie), publié par user-service quand l'administrateur
// active ou désactive un compte. Une pharmacie désactivée -> le simulateur propose de redistribuer ses quotas.
@JsonIgnoreProperties(ignoreUnknown = true)
public record UtilisateurStatutModifie(String utilisateurId, String role, boolean actif, String nom) {
}
