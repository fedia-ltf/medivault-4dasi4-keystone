package tn.esprit.medivault.rendezvous.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationAttenteResponse {
    private Long id;
    private String patientId;
    private Long demandeAttenteId;
    private Long propositionId;
    private Long creneauId;
    private String type;
    private String titre;
    private String message;
    private LocalDateTime dateCreation;
    private LocalDateTime dateExpiration;
    private boolean lue;
}
