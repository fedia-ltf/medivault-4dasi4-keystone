package tn.esprit.medivault.dossier.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import tn.esprit.medivault.dossier.dto.RendezVousResponse;

/**
 * Appel synchrone (OpenFeign) vers rendezvous-service, résolu par Eureka.
 * Contrat : « dossier -> rendezvous : existe-t-il un rendez-vous CONFIRME entre ce patient et ce médecin ? ».
 * Avant d'ajouter une consultation, dossier-service récupère ce rendez-vous et l'associe à la consultation.
 * Aucun rendez-vous (404) : consultation refusée (403). rendezvous-service indisponible : refus (503).
 */
@FeignClient(name = "rendezvous-service", fallbackFactory = RendezvousClientFallbackFactory.class)
public interface RendezvousClient {

    @GetMapping("/api/rendezvous/verification")
    RendezVousResponse rendezVousConfirme(@RequestParam("patientId") String patientId,
                                          @RequestParam("professionnelId") String professionnelId);
}
