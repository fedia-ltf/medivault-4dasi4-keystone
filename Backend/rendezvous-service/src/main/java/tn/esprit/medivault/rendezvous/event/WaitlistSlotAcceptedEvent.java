package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.accepted)
 * lorsqu'un patient accepte la proposition et que le rendez-vous est confirmé.
 */
public record WaitlistSlotAcceptedEvent(
        UUID eventId,
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        Long rendezVousId,
        String patientId,
        String professionnelId,
        LocalDateTime dateDebutCreneau
) {
    public WaitlistSlotAcceptedEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public WaitlistSlotAcceptedEvent(
            Long demandeAttenteId,
            Long propositionId,
            Long creneauId,
            Long rendezVousId,
            String patientId,
            String professionnelId,
            LocalDateTime dateDebutCreneau) {
        this(UUID.randomUUID(), demandeAttenteId, propositionId, creneauId, rendezVousId,
                patientId, professionnelId, dateDebutCreneau);
    }
}
