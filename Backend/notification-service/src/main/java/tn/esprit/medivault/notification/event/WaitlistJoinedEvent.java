package tn.esprit.medivault.notification.event;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

public record WaitlistJoinedEvent(
        UUID eventId,
        Long demandeAttenteId,
        String patientId,
        String professionnelId,
        String typeProfessionnel,
        LocalDate dateDebutSouhaitee,
        LocalDate dateFinSouhaitee,
        Set<DayOfWeek> joursPreferes,
        LocalTime heureDebut,
        LocalTime heureFin,
        LocalDateTime dateInscription
) {
}
