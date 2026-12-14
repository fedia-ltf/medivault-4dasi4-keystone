package tn.esprit.medivault.medicament.entities;

// Une simulation ne change rien tant que l'administrateur ne l'a pas approuvée.
public enum StatutSimulation {
    PROPOSEE,    // calculée, en attente de décision
    APPROUVEE,   // appliquée : les quotas du mois ont été modifiés
    REJETEE      // écartée : aucun quota n'a changé
}
