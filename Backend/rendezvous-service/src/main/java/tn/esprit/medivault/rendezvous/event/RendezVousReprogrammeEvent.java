package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé rendezvous.reprogramme)
 * lorsqu'un patient reprogramme un rendez-vous A_REPROGRAMMER sur un nouveau créneau.
 */
public record RendezVousReprogrammeEvent(
        Long ancienRendezVousId,
        Long nouveauRendezVousId,
        String patientId,
        String professionnelId,
        Long ancienCreneauId,
        Long nouveauCreneauId,
        LocalDateTime nouvelleDateDebut,
        LocalDateTime nouvelleDateFin
) {
}
