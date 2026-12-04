package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.accepted)
 * lorsqu'un patient accepte la proposition et que le rendez-vous est confirmé.
 */
public record WaitlistSlotAcceptedEvent(
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        Long rendezVousId,
        String patientId,
        String professionnelId,
        LocalDateTime dateDebutCreneau
) {
}
