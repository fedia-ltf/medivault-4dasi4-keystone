package tn.esprit.medivault.rendezvous.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâche planifiée qui détecte les propositions Smart Waitlist expirées
 * et réattribue automatiquement le créneau au patient FIFO suivant.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WaitlistScheduler {

    private final IWaitlistService waitlistService;
    private final IIndisponibiliteService indisponibiliteService;

    @Scheduled(fixedDelayString = "${medivault.waitlist.expiration-check-interval-ms:30000}")
    public void verifierExpirations() {
        int nb = waitlistService.expirerPropositionsEchues();
        if (nb > 0) {
            log.info("Smart Waitlist : {} proposition(s) expirée(s) traitée(s) automatiquement", nb);
        }
        int nbIndispo = indisponibiliteService.cloturerIndisponibilitesTerminees();
        if (nbIndispo > 0) {
            log.info("Smart Availability : {} indisponibilité(s) passée(s) clôturée(s)", nbIndispo);
        }
    }
}
