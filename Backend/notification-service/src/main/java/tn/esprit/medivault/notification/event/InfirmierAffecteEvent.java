package tn.esprit.medivault.notification.event;

import java.time.LocalDateTime;

/** Publié par soin-domicile-service (visite.infirmier.affecte) quand le pharmacien affecte un infirmier à une visite. */
public record InfirmierAffecteEvent(
        Long visiteId,
        String patientId,
        String medecinId,
        String pharmacieId,
        String typeSoin,
        LocalDateTime date,
        String adresse,
        String infirmierNom,
        String infirmierTelephone
) {
}
