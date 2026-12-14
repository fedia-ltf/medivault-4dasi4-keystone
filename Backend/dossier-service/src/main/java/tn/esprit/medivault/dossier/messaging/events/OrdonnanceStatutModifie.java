package tn.esprit.medivault.dossier.messaging.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/** Événement ordonnance.statut.modifie (ordonnance-service) : validation par la pharmacie, délivrance… */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrdonnanceStatutModifie(
        String ordonnanceId,
        String code,
        String patientId,
        String medecinId,
        String statut,
        LocalDateTime date
) {}
