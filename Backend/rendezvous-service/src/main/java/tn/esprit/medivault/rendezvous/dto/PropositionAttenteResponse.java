package tn.esprit.medivault.rendezvous.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PropositionAttenteResponse {
    private Long id;
    private Long demandeAttenteId;
    private Long creneauId;
    private String patientId;
    private String professionnelId;
    private LocalDateTime dateDebutCreneau;
    private LocalDateTime dateFinCreneau;
    private LocalDateTime dateProposition;
    private LocalDateTime dateExpiration;
    private LocalDateTime dateReponse;
    private StatutDemandeAttente statut;
}
