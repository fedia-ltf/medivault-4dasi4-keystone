package tn.esprit.medivault.rendezvous.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Tranche horaire de 30 minutes non disponible pour une réservation classique
 * (soit déjà réservée/occupée par un patient, soit non encore ouverte).
 * Les créneaux déjà libres ne sont jamais inclus ici.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreneauIndisponibleResponse {
    private String professionnelId;
    private TypeProfessionnel typeProfessionnel;
    private LocalDate date;
    private LocalDateTime dateDebut;
    private LocalDateTime dateFin;
    private String raison;
}
