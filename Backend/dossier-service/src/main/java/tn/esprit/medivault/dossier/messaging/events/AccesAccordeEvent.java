package tn.esprit.medivault.dossier.messaging.events;

import java.time.LocalDateTime;

public record AccesAccordeEvent(
        String patientId,
        String professionnelId,
        LocalDateTime date
) {}
