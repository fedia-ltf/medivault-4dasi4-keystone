package tn.esprit.medivault.dossier.messaging.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/** Événement ordonnance.annulee (ordonnance-service) : le médecin a annulé l'ordonnance avant sa délivrance. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrdonnanceAnnulee(
        String ordonnanceId,
        String code,
        String patientId,
        String medecinId,
        String motif,
        LocalDateTime date
) {}
