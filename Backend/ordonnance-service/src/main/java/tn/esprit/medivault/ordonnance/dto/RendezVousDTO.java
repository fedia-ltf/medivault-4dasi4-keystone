package tn.esprit.medivault.ordonnance.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Rendez-vous renvoyé par rendezvous-service (seuls les champs utiles à la vérification). */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class RendezVousDTO {
    private Long id;
    private String patientId;
    private String professionnelId;
    private String statut;
    private Long consultationId;
}
