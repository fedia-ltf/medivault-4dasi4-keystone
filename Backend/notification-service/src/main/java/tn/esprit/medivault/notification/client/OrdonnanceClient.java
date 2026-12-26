package tn.esprit.medivault.notification.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Récupère le PDF d'ordonnance généré par ordonnance-service afin de l'attacher aux e-mails centralisés.
 */
@FeignClient(name = "ordonnance-service", fallback = OrdonnanceClientFallback.class)
public interface OrdonnanceClient {

    @GetMapping("/api/ordonnances/{id}/pdf")
    byte[] telechargerPdf(@PathVariable("id") Long ordonnanceId);
}
