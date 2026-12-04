package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.expired)
 * lorsqu'une proposition n'a pas reçu de réponse avant son expiration.
 */
public record WaitlistSlotExpiredEvent(
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        String patientId,
        String professionnelId,
        LocalDateTime dateExpiration
) {
}
