package tn.esprit.medivault.rendezvous.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tn.esprit.medivault.rendezvous.enums.StatutIndisponibilite;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IndisponibiliteResponse {
    private Long id;
    private String professionnelId;
    private TypeProfessionnel typeProfessionnel;
    private LocalDateTime dateDebut;
    private LocalDateTime dateFin;
    private String motif;
    private LocalDateTime dateCreation;
    private StatutIndisponibilite statut;
    private int nombreCreneauxBloques;
    private int nombreRendezVousImpactes;
    private List<RendezVousResponse> rendezVousImpactes;
}
