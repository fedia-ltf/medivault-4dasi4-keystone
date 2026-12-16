package tn.esprit.medivault.ordonnance.messaging;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Événement ordonnance.annulee : le médecin a annulé une ordonnance qui n'était pas encore délivrée.
 * Consommé par dossier-service (l'ordonnance passe ANNULEE dans le dossier) et par notification-service
 * (côté utilisateurs : le patient, et la pharmacie si elle l'avait validée, sont prévenus).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrdonnanceAnnuleeEvent {
    private Long ordonnanceId;
    private String code;
    private String patientId;
    private String medecinId;
    private String motif;
    private LocalDateTime date;
}
