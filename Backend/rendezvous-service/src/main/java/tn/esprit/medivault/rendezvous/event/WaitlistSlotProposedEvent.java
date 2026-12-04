package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.proposed)
 * lorsqu'un créneau compatible est temporairement réservé et proposé au patient.
 */
public record WaitlistSlotProposedEvent(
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
}
