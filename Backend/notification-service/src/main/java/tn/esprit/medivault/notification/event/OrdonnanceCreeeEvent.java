package tn.esprit.medivault.notification.event;

import java.time.LocalDate;

public record OrdonnanceCreeeEvent(
        Long ordonnanceId,
        String code,
        String patientId,
        String medecinId,
        LocalDate dateEmission
) {
}
