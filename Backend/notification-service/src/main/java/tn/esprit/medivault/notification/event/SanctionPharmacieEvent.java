package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

public record SanctionPharmacieEvent(
        String pharmacieId,
        String niveau,
        String motif,
        LocalDateTime date
) {
}
