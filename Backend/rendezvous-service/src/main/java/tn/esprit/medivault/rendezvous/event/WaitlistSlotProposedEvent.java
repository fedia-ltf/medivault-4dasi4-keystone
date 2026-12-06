package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.proposed)
 * lorsqu'un créneau compatible est temporairement réservé et proposé au patient.
 */
public record WaitlistSlotProposedEvent(
        UUID eventId,
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        String patientId,
        String professionnelId,
        String typeProfessionnel,
        LocalDateTime dateDebutCreneau,
        LocalDateTime dateFinCreneau,
        LocalDateTime dateExpiration,
        String message
) {
    public WaitlistSlotProposedEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public WaitlistSlotProposedEvent(
            Long demandeAttenteId,
            Long propositionId,
            Long creneauId,
            String patientId,
            String professionnelId,
            String typeProfessionnel,
            LocalDateTime dateDebutCreneau,
            LocalDateTime dateFinCreneau,
            LocalDateTime dateExpiration,
            String message) {
        this(UUID.randomUUID(), demandeAttenteId, propositionId, creneauId, patientId,
                professionnelId, typeProfessionnel, dateDebutCreneau, dateFinCreneau, dateExpiration, message);
    }
}
