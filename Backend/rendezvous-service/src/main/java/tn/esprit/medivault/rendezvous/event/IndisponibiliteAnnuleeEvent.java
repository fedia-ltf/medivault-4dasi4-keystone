package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé indisponibilite.annulee)
 * lorsqu'une indisponibilité est annulée et les créneaux débloqués.
 */
public record IndisponibiliteAnnuleeEvent(
        UUID eventId,
        Long indisponibiliteId,
        String professionnelId,
        LocalDateTime dateDebut,
        LocalDateTime dateFin,
        int nombreCreneauxDebloques
) {
    public IndisponibiliteAnnuleeEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public IndisponibiliteAnnuleeEvent(
            Long indisponibiliteId,
            String professionnelId,
            LocalDateTime dateDebut,
            LocalDateTime dateFin,
            int nombreCreneauxDebloques) {
        this(UUID.randomUUID(), indisponibiliteId, professionnelId, dateDebut, dateFin, nombreCreneauxDebloques);
    }
}
