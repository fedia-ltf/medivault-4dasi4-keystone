package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

/** Événement ordonnance.annulee (ordonnance-service) : le médecin a annulé une ordonnance non délivrée. */
public record OrdonnanceAnnuleeEvent(
        Long ordonnanceId,
        String code,
        String patientId,
        String medecinId,
        String motif,
        LocalDateTime date
) {
}
