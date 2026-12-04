package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé rendezvous.a-reprogrammer)
 * lorsqu'un rendez-vous confirmé est impacté par une indisponibilité du professionnel.
 */
public record RendezVousAReprogrammerEvent(
        Long rendezVousId,
        Long indisponibiliteId,
        String patientId,
        String professionnelId,
        String typeProfessionnel,
        LocalDateTime dateDebutInitiale,
        LocalDateTime dateFinInitiale,
        String motifIndisponibilite,
        String message
) {
}
