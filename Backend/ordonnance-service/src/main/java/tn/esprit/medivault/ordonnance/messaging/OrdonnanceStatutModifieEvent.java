package tn.esprit.medivault.ordonnance.messaging;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Événement ordonnance.statut.modifie : le statut d'une ordonnance a changé après sa création
 * (validation par le pharmacien, délivrance partielle ou totale).
 * dossier-service le consomme pour ajouter l'ordonnance au dossier du patient (si absente) et afficher son statut.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrdonnanceStatutModifieEvent {
    private Long ordonnanceId;
    private String code;
    private String patientId;
    private String medecinId;
    private String statut;
    private LocalDateTime date;
}
