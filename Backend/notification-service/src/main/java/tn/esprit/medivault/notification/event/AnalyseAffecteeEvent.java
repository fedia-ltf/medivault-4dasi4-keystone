package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

public record AnalyseAffecteeEvent(
        Long analyseId,
        String patientId,
        String medecinId,
        String laboratoireId,
        String typeAnalyse,
        Long rendezVousId,
        LocalDateTime date
) {
}
