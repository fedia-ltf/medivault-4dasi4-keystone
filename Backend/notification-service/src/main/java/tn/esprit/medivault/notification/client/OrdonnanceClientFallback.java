package tn.esprit.medivault.notification.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class OrdonnanceClientFallback implements OrdonnanceClient {

    @Override
    public byte[] telechargerPdf(Long ordonnanceId) {
        log.debug("Fallback OrdonnanceClient : impossible de récupérer le PDF de l'ordonnance #{}", ordonnanceId);
        return null;
    }
}
