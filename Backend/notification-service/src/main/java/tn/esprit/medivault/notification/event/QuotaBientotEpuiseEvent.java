package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

public record QuotaBientotEpuiseEvent(
        String pharmacieId,
        Long medicamentId,
        String medicamentNom,
        int pourcentageUtilise,
        int reste,
        LocalDateTime date
) {
}
