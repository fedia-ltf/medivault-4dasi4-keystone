package tn.esprit.medivault.medicament.verification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

// Mode "simule" (par défaut) : permet de tester toute l'API sans ordonnance-service ni user-service.
// Ordonnances fictives (id des médicaments = ceux des données de démonstration) :
//   ORD-2026-0101 et ORD-2026-0102 : VALIDEE, tous les médicaments, 20 boîtes chacun
//   ORD-2026-0103                  : VALIDEE, seulement les médicaments 1 et 3, 10 boîtes chacun
//   ORD-2026-0104                  : EN_ATTENTE_VERIFICATION (refusée par RG1)
//   ORD-2026-0105                  : DELIVREE (refusée par RG1)
//   ORD-2026-0106                  : VALIDEE, tous les médicaments, pour patient-6 (allergique à la morphine)
//   toute autre ordonnance : introuvable
// Pharmacie inactive : tout identifiant qui commence par "off-".
@Service
@ConditionalOnProperty(name = "medivault.integration.mode", havingValue = "simule", matchIfMissing = true)
public class VerificationSimulee implements VerificationExterne {

    private static final List<OrdonnanceVerifiee.Ligne> TOUS = List.of(
            ligne(1L, 20), ligne(2L, 20), ligne(3L, 20), ligne(4L, 20), ligne(5L, 20), ligne(6L, 20), ligne(7L, 20));

    private static final Map<String, OrdonnanceVerifiee> ORDONNANCES = Map.of(
            "ORD-2026-0101", new OrdonnanceVerifiee(101L, "ORD-2026-0101", "patient-1", "VALIDEE", TOUS),
            "ORD-2026-0102", new OrdonnanceVerifiee(102L, "ORD-2026-0102", "patient-2", "VALIDEE", TOUS),
            "ORD-2026-0103", new OrdonnanceVerifiee(103L, "ORD-2026-0103", "patient-3", "VALIDEE", List.of(ligne(1L, 10), ligne(3L, 10))),
            "ORD-2026-0104", new OrdonnanceVerifiee(104L, "ORD-2026-0104", "patient-4", "EN_ATTENTE_VERIFICATION", TOUS),
            "ORD-2026-0105", new OrdonnanceVerifiee(105L, "ORD-2026-0105", "patient-5", "DELIVREE", TOUS),
            "ORD-2026-0106", new OrdonnanceVerifiee(106L, "ORD-2026-0106", "patient-6", "VALIDEE", TOUS));

    // Dossiers fictifs : patient-6 est allergique à la morphine
    private static final Map<String, List<String>> ALLERGIES = Map.of("patient-6", List.of("Morphine", "Pénicilline"));

    private static OrdonnanceVerifiee.Ligne ligne(Long medicamentId, int quantite) {
        return new OrdonnanceVerifiee.Ligne(medicamentId, quantite);
    }

    @Override
    public OrdonnanceVerifiee ordonnance(String code) {
        return ORDONNANCES.get(code.toUpperCase());
    }

    @Override
    public boolean pharmacieActive(String pharmacieId) {
        return !pharmacieId.startsWith("off-");
    }

    @Override
    public List<String> allergies(String patientId) {
        return patientId == null ? List.of() : ALLERGIES.getOrDefault(patientId, List.of());
    }

    // Les ordonnances fictives VALIDEE (0101, 0102, 0103, 0106) : boîtes prescrites pour ce médicament
    @Override
    public Optional<Integer> boitesPrescritesEnAttente(Long medicamentId) {
        return Optional.of(ORDONNANCES.values().stream().filter(OrdonnanceVerifiee::valide)
                .flatMap(o -> o.ligne(medicamentId).stream()).mapToInt(l -> l.quantite() == null ? 0 : l.quantite()).sum());
    }
}