package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

public record ResultatDisponibleEvent(
        Long analyseId,
        String patientId,
        String medecinId,
        String laboratoireId,
        String typeAnalyse,
        LocalDateTime date
) {
}
