package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé rendezvous.reprogramme)
 * lorsqu'un patient reprogramme un rendez-vous A_REPROGRAMMER sur un nouveau créneau.
 */
public record RendezVousReprogrammeEvent(
        UUID eventId,
        Long ancienRendezVousId,
        Long nouveauRendezVousId,
        String patientId,
        String professionnelId,
        Long ancienCreneauId,
        Long nouveauCreneauId,
        LocalDateTime nouvelleDateDebut,
        LocalDateTime nouvelleDateFin
) {
    public RendezVousReprogrammeEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public RendezVousReprogrammeEvent(
            Long ancienRendezVousId,
            Long nouveauRendezVousId,
            String patientId,
            String professionnelId,
            Long ancienCreneauId,
            Long nouveauCreneauId,
            LocalDateTime nouvelleDateDebut,
            LocalDateTime nouvelleDateFin) {
        this(UUID.randomUUID(), ancienRendezVousId, nouveauRendezVousId, patientId,
                professionnelId, ancienCreneauId, nouveauCreneauId, nouvelleDateDebut, nouvelleDateFin);
    }
}
