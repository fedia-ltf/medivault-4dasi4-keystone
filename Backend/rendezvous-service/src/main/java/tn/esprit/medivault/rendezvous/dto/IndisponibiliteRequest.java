package tn.esprit.medivault.rendezvous.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IndisponibiliteRequest {

    @NotBlank(message = "L'identifiant du professionnel est obligatoire")
    private String professionnelId;

    private TypeProfessionnel typeProfessionnel;

    @NotNull(message = "La date de début est obligatoire")
    private LocalDateTime dateDebut;

    @NotNull(message = "La date de fin est obligatoire")
    private LocalDateTime dateFin;

    @NotBlank(message = "Le motif est obligatoire")
    private String motif;

    /**
     * Si false et que des rendez-vous confirmés sont impactés, le serveur renvoie 409
     * afin que l'interface affiche les rendez-vous impactés et demande confirmation.
     */
    @Builder.Default
    private Boolean confirmerImpact = true;
}
