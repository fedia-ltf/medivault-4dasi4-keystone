package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.expired)
 * lorsqu'une proposition n'a pas reçu de réponse avant son expiration.
 */
public record WaitlistSlotExpiredEvent(
        UUID eventId,
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        String patientId,
        String professionnelId,
        LocalDateTime dateExpiration
) {
    public WaitlistSlotExpiredEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public WaitlistSlotExpiredEvent(
            Long demandeAttenteId,
            Long propositionId,
            Long creneauId,
            String patientId,
            String professionnelId,
            LocalDateTime dateExpiration) {
        this(UUID.randomUUID(), demandeAttenteId, propositionId, creneauId, patientId, professionnelId, dateExpiration);
    }
}
