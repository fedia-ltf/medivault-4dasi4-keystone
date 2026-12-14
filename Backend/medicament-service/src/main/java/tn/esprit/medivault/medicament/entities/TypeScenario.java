package tn.esprit.medivault.medicament.entities;

// Les scénarios de crise que l'administrateur peut tester dans le simulateur (avant de toucher aux vrais quotas).
public enum TypeScenario {
    HAUSSE_DEMANDE,       // la demande augmente de X % (épidémie, pénurie ailleurs...)
    FERMETURE_PHARMACIE,  // une pharmacie ferme ou est désactivée : ses patients vont ailleurs
    BAISSE_STOCK          // le stock national baisse de X % (retard du fournisseur)
}
