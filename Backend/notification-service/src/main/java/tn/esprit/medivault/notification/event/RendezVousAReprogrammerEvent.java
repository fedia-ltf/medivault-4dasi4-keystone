package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;
import java.util.UUID;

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
}
