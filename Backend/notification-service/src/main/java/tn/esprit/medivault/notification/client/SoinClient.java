package tn.esprit.medivault.notification.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.medivault.notification.dto.VisiteSummaryResponse;

/**
 * Récupère les détails et la fiche de soin PDF depuis soin-domicile-service
 * pour centraliser tous les envois WhatsApp (automatiques et manuels) dans notification-service.
 */
@FeignClient(name = "soin-domicile-service", fallback = SoinClientFallback.class)
public interface SoinClient {

    @GetMapping("/api/visites/{id}")
    VisiteSummaryResponse getVisite(@PathVariable("id") Long visiteId);

    @GetMapping("/api/visites/{id}/fiche")
    byte[] telechargerFichePdf(@PathVariable("id") Long visiteId);
}
