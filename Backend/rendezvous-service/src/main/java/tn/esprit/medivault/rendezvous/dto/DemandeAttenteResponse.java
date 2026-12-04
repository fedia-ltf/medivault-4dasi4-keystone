package tn.esprit.medivault.rendezvous.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tn.esprit.medivault.rendezvous.enums.PreferenceMoment;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DemandeAttenteResponse {
    private Long id;
    private String patientId;
    private String professionnelId;
    private TypeProfessionnel typeProfessionnel;
    private LocalDate dateDebutSouhaitee;
    private LocalDate dateFinSouhaitee;
    private Set<DayOfWeek> joursPreferes;
    private LocalTime heureDebut;
    private LocalTime heureFin;
    private PreferenceMoment preferenceMoment;
    private String motif;
    private String description;
    private Long analyseId;
    private LocalDateTime dateInscription;
    private StatutDemandeAttente statut;
    private Long creneauProposeId;
    private Long propositionActiveId;
    private LocalDateTime dateExpirationProposition;
    private Long rendezVousConfirmeId;
    private PropositionAttenteResponse propositionActive;
    private List<PropositionAttenteResponse> propositions;
}
