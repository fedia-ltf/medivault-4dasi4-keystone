package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

/** Publié par soin-domicile-service (visite.demandee) quand un patient demande un soin à domicile. */
public record VisiteDemandeeEvent(
        Long visiteId,
        String patientId,
        String pharmacieId,
        String typeSoin,
        LocalDateTime date,
        String adresse,
        String dose
) {
}
