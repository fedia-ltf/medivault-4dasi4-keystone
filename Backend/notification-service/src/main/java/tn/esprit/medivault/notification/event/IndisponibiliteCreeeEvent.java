package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record IndisponibiliteCreeeEvent(
        UUID eventId,
        Long indisponibiliteId,
        String professionnelId,
        String typeProfessionnel,
        LocalDateTime dateDebut,
        LocalDateTime dateFin,
        String motif,
        int nombreCreneauxBloques,
        int nombreRendezVousImpactes
) {
}
