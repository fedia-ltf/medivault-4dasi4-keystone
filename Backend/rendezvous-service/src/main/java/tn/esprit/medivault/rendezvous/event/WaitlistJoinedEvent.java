package tn.esprit.medivault.rendezvous.event;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

/**
 * Publié sur RabbitMQ (exchange medivault.events, clé waitlist.joined)
 * lorsqu'un patient rejoint la liste d'attente intelligente.
 */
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
    public WaitlistJoinedEvent {
        if (eventId == null) {
            eventId = UUID.randomUUID();
        }
    }

    public WaitlistJoinedEvent(
            Long demandeAttenteId,
            String patientId,
            String professionnelId,
            String typeProfessionnel,
            LocalDate dateDebutSouhaitee,
            LocalDate dateFinSouhaitee,
            Set<DayOfWeek> joursPreferes,
            LocalTime heureDebut,
            LocalTime heureFin,
            LocalDateTime dateInscription) {
        this(UUID.randomUUID(), demandeAttenteId, patientId, professionnelId, typeProfessionnel,
                dateDebutSouhaitee, dateFinSouhaitee, joursPreferes, heureDebut, heureFin, dateInscription);
    }
}
