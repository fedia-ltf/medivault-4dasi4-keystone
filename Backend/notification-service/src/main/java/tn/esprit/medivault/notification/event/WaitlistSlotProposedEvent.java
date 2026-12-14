package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;
import java.util.UUID;

public record WaitlistSlotProposedEvent(
        UUID eventId,
        Long demandeAttenteId,
        Long propositionId,
        Long creneauId,
        String patientId,
        String professionnelId,
        String typeProfessionnel,
        LocalDateTime dateDebutCreneau,
        LocalDateTime dateFinCreneau,
        LocalDateTime dateExpiration,
        String message
) {
}
