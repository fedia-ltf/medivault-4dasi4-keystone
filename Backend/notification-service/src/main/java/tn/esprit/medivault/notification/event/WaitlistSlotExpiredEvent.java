package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record WaitlistSlotExpiredEvent(
        UUID eventId,
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        String patientId,
        String professionnelId,
        LocalDateTime dateExpiration
) {
}
