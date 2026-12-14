package tn.esprit.medivault.medicament.verification;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import tn.esprit.medivault.medicament.clients.DossierClient;
import tn.esprit.medivault.medicament.clients.OrdonnanceClient;
import tn.esprit.medivault.medicament.clients.UtilisateurClient;
import tn.esprit.medivault.medicament.dto.ExterneDtos;
import tn.esprit.medivault.medicament.exceptions.ObjetExterneIntrouvableException;
import tn.esprit.medivault.medicament.exceptions.ServiceIndisponibleException;

import java.util.List;
import java.util.Optional;

// Mode "reel" : vraies communications synchrones (Feign + Eureka + Resilience4j).
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "medivault.integration.mode", havingValue = "reel")
public class VerificationFeign implements VerificationExterne {

    private final OrdonnanceClient ordonnances;
    private final UtilisateurClient utilisateurs;
    private final DossierClient dossiers;

    @Override
    public OrdonnanceVerifiee ordonnance(String code) {
        try {
            ExterneDtos.Ordonnance o = ordonnances.parCode(code);
            if (o == null) {
                return null;
            }
            List<OrdonnanceVerifiee.Ligne> lignes = o.lignes() == null ? List.of()
                    : o.lignes().stream().map(l -> new OrdonnanceVerifiee.Ligne(l.medicamentId(), l.quantite())).toList();
            return new OrdonnanceVerifiee(o.id(), o.code(), o.patientId(), o.statut(), lignes);
        } catch (ObjetExterneIntrouvableException e) {
            return null;
        }
    }

    @Override
    public boolean pharmacieActive(String pharmacieId) {
        try {
            ExterneDtos.Utilisateur u = utilisateurs.parId(pharmacieId);
            return u != null && u.actif();
        } catch (ObjetExterneIntrouvableException e) {
            return false;
        }
    }

    @Override
    public List<String> allergies(String patientId) {
        if (patientId == null || patientId.isBlank()) {
            return List.of();
        }
        ExterneDtos.Allergies a = dossiers.allergies(patientId);   // le plan B renvoie une liste vide
        return a == null || a.allergies() == null ? List.of() : a.allergies();
    }

    @Override
    public Optional<Integer> boitesPrescritesEnAttente(Long medicamentId) {
        try {
            int total = 0;
            for (String statut : List.of("VALIDEE", "PARTIELLEMENT_DELIVREE")) {
                List<ExterneDtos.Ordonnance> liste = ordonnances.parMedicament(medicamentId, statut);
                if (liste == null) continue;
                for (ExterneDtos.Ordonnance o : liste) {
                    if (o.lignes() == null) continue;
                    for (ExterneDtos.Ligne l : o.lignes()) {
                        if (medicamentId.equals(l.medicamentId()) && l.quantite() != null) {
                            total += Math.max(0, l.quantite() - (l.quantiteDelivree() == null ? 0 : l.quantiteDelivree()));
                        }
                    }
                }
            }
            return Optional.of(total);
        } catch (ServiceIndisponibleException e) {
            return Optional.empty();
        }
    }
}
