package tn.esprit.medivault.notification.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.notification.entity.LivraisonNotification;
import tn.esprit.medivault.notification.enums.StatutLivraison;
import tn.esprit.medivault.notification.repository.LivraisonNotificationRepository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Planificateur de relance automatique des livraisons EMAIL / WHATSAPP / WEB en échec transitoire.
 */
@Component
@ConditionalOnProperty(name = "medivault.retry.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class NotificationRetryScheduler {

    private final LivraisonNotificationRepository livraisonRepository;
    private final MultiChannelDispatcher multiChannelDispatcher;

    @Scheduled(fixedDelayString = "${medivault.retry.interval-ms:30000}")
    public void relancerLivraisonsEchouees() {
        List<LivraisonNotification> aRelancer = livraisonRepository
                .findARelancer(StatutLivraison.FAILED, LocalDateTime.now());
        if (aRelancer.isEmpty()) {
            return;
        }
        log.info("Relance automatique de {} livraison(s) de notification en échec transitoire", aRelancer.size());
        for (LivraisonNotification livraison : aRelancer) {
            try {
                multiChannelDispatcher.relancerPourScheduler(livraison);
            } catch (RuntimeException ex) {
                log.warn("Erreur lors de la relance de la livraison #{} ({}) : {}",
                        livraison.getId(), livraison.getCanal(), ex.getMessage());
            }
        }
    }
}
