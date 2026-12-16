package tn.esprit.medivault.ordonnance.scheduling;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.ordonnance.services.OrdonnanceService;

import java.time.LocalDate;

/**
 * Une ordonnance est valable 3 mois : chaque nuit (et au démarrage, au cas où le poste était éteint à minuit),
 * les ordonnances périmées passent EXPIREE.
 */
@Component
@Slf4j
public class ExpirationOrdonnances {

    private final OrdonnanceService service;

    public ExpirationOrdonnances(OrdonnanceService service) {
        this.service = service;
    }

    @Scheduled(cron = "${medivault.ordonnance.expiration-cron:0 10 0 * * *}")
    public void chaqueNuit() {
        service.expirerOrdonnances(LocalDate.now());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void auDemarrage() {
        try {
            service.expirerOrdonnances(LocalDate.now());
        } catch (RuntimeException e) {
            log.warn("Expiration des ordonnances au démarrage impossible : {}", e.getMessage());
        }
    }
}
