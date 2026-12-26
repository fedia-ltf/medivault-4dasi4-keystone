package tn.esprit.medivault.notification.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VisiteSummaryResponse(
        Long id,
        String patientId,
        String pharmacieId,
        String typeSoin,
        LocalDateTime date,
        String adresse,
        String infirmierNom,
        String infirmierTelephone,
        String dose,
        Long ordonnanceId
) {
}
