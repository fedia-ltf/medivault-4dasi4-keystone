package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé rendezvous.a-reprogrammer)
 * lorsqu'un rendez-vous confirmé est impacté par une indisponibilité du professionnel.
 */
public record RendezVousAReprogrammerEvent(
        UUID eventId,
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
    public RendezVousAReprogrammerEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public RendezVousAReprogrammerEvent(
            Long rendezVousId,
            Long indisponibiliteId,
            String patientId,
            String professionnelId,
            String typeProfessionnel,
            LocalDateTime dateDebutInitiale,
            LocalDateTime dateFinInitiale,
            String motifIndisponibilite,
            String message) {
        this(UUID.randomUUID(), rendezVousId, indisponibiliteId, patientId, professionnelId,
                typeProfessionnel, dateDebutInitiale, dateFinInitiale, motifIndisponibilite, message);
    }
}
