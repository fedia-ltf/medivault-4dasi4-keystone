package tn.esprit.medivault.medicament.verification;

import java.util.List;
import java.util.Optional;

// Les deux vérifications que medicament-service demande aux autres microservices avant une vente.
// Deux implémentations existent (voir medivault.integration.mode dans application.properties) :
//   - "reel"   : VerificationFeign, appelle vraiment ordonnance-service et user-service
//   - "simule" : VerificationSimulee, des données fictives pour travailler seul (par défaut)
public interface VerificationExterne {

    // L'ordonnance trouvée, ou null si elle n'existe pas.
    // Lance ServiceIndisponibleException (503) si ordonnance-service ne répond pas.
    OrdonnanceVerifiee ordonnance(String code);

    // true si le compte du pharmacien est actif. Lance ServiceIndisponibleException (503) si user-service ne répond pas.
    boolean pharmacieActive(String pharmacieId);

    // Allergies du patient (dossier-service). Liste vide si le patient n'a pas de dossier ou si dossier-service
    // ne répond pas : la sécurité allergie s'ajoute aux règles, elle ne bloque pas toutes les ventes en cas de panne.
    List<String> allergies(String patientId);

    // Boîtes encore à délivrer sur les ordonnances validées qui contiennent ce médicament (ordonnance-service).
    // Vide si ordonnance-service ne répond pas (le simulateur l'indique alors dans ses remarques).
    Optional<Integer> boitesPrescritesEnAttente(Long medicamentId);
}