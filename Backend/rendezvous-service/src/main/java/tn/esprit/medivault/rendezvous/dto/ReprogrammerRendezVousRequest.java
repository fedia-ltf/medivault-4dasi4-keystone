package tn.esprit.medivault.rendezvous.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReprogrammerRendezVousRequest {

    @NotNull(message = "L'identifiant du nouveau créneau est obligatoire")
    private Long nouveauCreneauId;
}
