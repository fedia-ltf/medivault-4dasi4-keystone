package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé indisponibilite.annulee)
 * lorsqu'une indisponibilité est annulée et les créneaux débloqués.
 */
public record IndisponibiliteAnnuleeEvent(
        Long indisponibiliteId,
        String professionnelId,
        LocalDateTime dateDebut,
        LocalDateTime dateFin,
        int nombreCreneauxDebloques
) {
}
