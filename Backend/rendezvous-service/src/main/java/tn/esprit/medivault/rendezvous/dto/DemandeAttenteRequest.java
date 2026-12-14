package tn.esprit.medivault.rendezvous.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tn.esprit.medivault.rendezvous.enums.PreferenceMoment;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DemandeAttenteRequest {

    @NotBlank(message = "L'identifiant du patient est obligatoire")
    private String patientId;

    @NotBlank(message = "L'identifiant du professionnel est obligatoire")
    private String professionnelId;

    @NotNull(message = "Le type de professionnel est obligatoire")
    private TypeProfessionnel typeProfessionnel;

    @NotNull(message = "La date de début souhaitée est obligatoire")
    private LocalDate dateDebutSouhaitee;

    @NotNull(message = "La date de fin souhaitée est obligatoire")
    private LocalDate dateFinSouhaitee;

    private Set<DayOfWeek> joursPreferes;

    @NotNull(message = "L'heure de début est obligatoire")
    private LocalTime heureDebut;

    @NotNull(message = "L'heure de fin est obligatoire")
    private LocalTime heureFin;

    @Builder.Default
    private PreferenceMoment preferenceMoment = PreferenceMoment.INDIFFERENT;

    @NotBlank(message = "Le motif est obligatoire")
    private String motif;

    private String description;

    /** Obligatoire si le professionnel est un LABORANTIN. */
    private Long analyseId;
}
