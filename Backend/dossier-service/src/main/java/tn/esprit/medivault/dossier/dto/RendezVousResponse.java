package tn.esprit.medivault.dossier.dto;

import java.time.LocalDateTime;

/**
 * Vue réduite d'un rendez-vous renvoyé par rendezvous-service (les autres champs sont ignorés).
 */
public record RendezVousResponse(
        Long id,
        String patientId,
        String professionnelId,
        String statut,
        LocalDateTime dateDebut
) {}
