package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;
import java.util.UUID;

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
}
