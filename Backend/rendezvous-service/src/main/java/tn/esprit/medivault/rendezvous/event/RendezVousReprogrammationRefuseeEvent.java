package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé rendezvous.reprogrammation-refusee)
 * lorsqu'un patient décline explicitement les créneaux alternatifs proposés sans annuler le RDV.
 * Permet au professionnel / notification-service d'en être informé et de suivre le dossier.
 */
public record RendezVousReprogrammationRefuseeEvent(
        UUID eventId,
        Long rendezVousId,
        Long indisponibiliteId,
        String patientId,
        String professionnelId,
        String typeProfessionnel,
        LocalDateTime dateDebutInitiale,
        LocalDateTime dateFinInitiale,
        LocalDateTime dateRefus
) {
    public RendezVousReprogrammationRefuseeEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public RendezVousReprogrammationRefuseeEvent(
            Long rendezVousId,
            Long indisponibiliteId,
            String patientId,
            String professionnelId,
            String typeProfessionnel,
            LocalDateTime dateDebutInitiale,
            LocalDateTime dateFinInitiale,
            LocalDateTime dateRefus) {
        this(UUID.randomUUID(), rendezVousId, indisponibiliteId, patientId, professionnelId,
                typeProfessionnel, dateDebutInitiale, dateFinInitiale, dateRefus);
    }
}
