package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record IndisponibiliteAnnuleeEvent(
        UUID eventId,
        Long indisponibiliteId,
        String professionnelId,
        LocalDateTime dateDebut,
        LocalDateTime dateFin,
        int nombreCreneauxDebloques
) {
}
