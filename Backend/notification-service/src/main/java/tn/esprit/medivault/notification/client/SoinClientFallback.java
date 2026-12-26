package tn.esprit.medivault.notification.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.notification.dto.VisiteSummaryResponse;

@Component
@Slf4j
public class SoinClientFallback implements SoinClient {

    @Override
    public VisiteSummaryResponse getVisite(Long visiteId) {
        log.debug("Fallback SoinClient : visite #{} indisponible", visiteId);
        return null;
    }

    @Override
    public byte[] telechargerFichePdf(Long visiteId) {
        log.debug("Fallback SoinClient : fiche PDF visite #{} indisponible", visiteId);
        return null;
    }
}
