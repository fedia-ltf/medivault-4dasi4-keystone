package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

public record RendezVousConfirmeEvent(
        Long rendezVousId,
        String patientId,
        String professionnelId,
        String typeProfessionnel,
        Long analyseId,
        LocalDateTime date
) {
}
