package tn.esprit.medivault.medicament.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.medivault.medicament.dto.ExterneDtos;

// CLIENT FEIGN vers dossier-service (documentation : "Synchrone 3") : les allergies du patient,
// vérifiées avant chaque vente d'un médicament sensible.
@FeignClient(name = "dossier-service", fallbackFactory = DossierClientFallbackFactory.class)
public interface DossierClient {

    // GET /api/dossiers/patient/{patientId}/allergies : { patientId, allergies: ["Morphine", ...] }
    @GetMapping("/api/dossiers/patient/{patientId}/allergies")
    ExterneDtos.Allergies allergies(@PathVariable("patientId") String patientId);
}
