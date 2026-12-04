package tn.esprit.medivault.rendezvous.event;

import java.time.LocalDateTime;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé indisponibilite.creee)
 * lorsqu'un professionnel déclare une indisponibilité.
 */
public record IndisponibiliteCreeeEvent(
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
