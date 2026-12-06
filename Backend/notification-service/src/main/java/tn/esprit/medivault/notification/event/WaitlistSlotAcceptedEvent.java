package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record WaitlistSlotAcceptedEvent(
        UUID eventId,
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        Long rendezVousId,
        String patientId,
        String professionnelId,
        LocalDateTime dateDebutCreneau
) {
}
