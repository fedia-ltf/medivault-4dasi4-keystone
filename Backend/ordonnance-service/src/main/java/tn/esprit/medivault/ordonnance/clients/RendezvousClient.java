package tn.esprit.medivault.ordonnance.clients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.medivault.ordonnance.dto.RendezVousDTO;

/**
 * Appel synchrone (OpenFeign) vers rendezvous-service, résolu par Eureka.
 * Contrat : « ordonnance -> rendezvous : quel est le rendez-vous associé à la consultation ? ».
 * À la création d'une ordonnance rattachée à une consultation, ordonnance-service vérifie que ce rendez-vous
 * existe et qu'il concerne le même patient et le même médecin.
 */
@FeignClient(name = "rendezvous-service", fallbackFactory = RendezvousClientFallbackFactory.class)
public interface RendezvousClient {

    @GetMapping("/api/rendezvous/consultation/{consultationId}")
    RendezVousDTO getRendezVousParConsultation(@PathVariable("consultationId") Long consultationId);
}
