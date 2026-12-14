package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé indisponibilite.creee)
 * lorsqu'un professionnel déclare une indisponibilité.
 */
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
    public IndisponibiliteCreeeEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public IndisponibiliteCreeeEvent(
            Long indisponibiliteId,
            String professionnelId,
            String typeProfessionnel,
            LocalDateTime dateDebut,
            LocalDateTime dateFin,
            String motif,
            int nombreCreneauxBloques,
            int nombreRendezVousImpactes) {
        this(UUID.randomUUID(), indisponibiliteId, professionnelId, typeProfessionnel,
                dateDebut, dateFin, motif, nombreCreneauxBloques, nombreRendezVousImpactes);
    }
}
