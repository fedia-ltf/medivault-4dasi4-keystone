package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.rejected)
 * lorsqu'un patient refuse une proposition de créneau.
 */
public record WaitlistSlotRejectedEvent(
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        String patientId,
        String professionnelId,
        LocalDateTime dateReponse
) {
}
