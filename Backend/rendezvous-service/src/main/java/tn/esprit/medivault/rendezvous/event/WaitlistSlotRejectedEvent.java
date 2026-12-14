package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.rejected)
 * lorsqu'un patient refuse une proposition de créneau.
 */
public record WaitlistSlotRejectedEvent(
        UUID eventId,
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        String patientId,
        String professionnelId,
        LocalDateTime dateReponse
) {
    public WaitlistSlotRejectedEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public WaitlistSlotRejectedEvent(
            Long demandeAttenteId,
            Long propositionId,
            Long creneauId,
            String patientId,
            String professionnelId,
            LocalDateTime dateReponse) {
        this(UUID.randomUUID(), demandeAttenteId, propositionId, creneauId, patientId, professionnelId, dateReponse);
    }
}
