package tn.esprit.medivault.soindomicile.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OrdonnanceDTO(Long id, String code, String patientId, String statut, LocalDate dateExpiration,
                            List<Ligne> lignes) {

    public OrdonnanceDTO(Long id, String code, String patientId, String statut, LocalDate dateExpiration) {
        this(id, code, patientId, statut, dateExpiration, List.of());
    }

    /** Médicament prescrit (nom et posologie, repris sur la fiche de soin). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Ligne(Long medicamentId, String nomMedicament, String posologie) {
    }

    /** La ligne du médicament donné, ou null. */
    public Ligne ligne(Long medicamentId) {
        if (lignes == null || medicamentId == null) return null;
        return lignes.stream().filter(l -> medicamentId.equals(l.medicamentId())).findFirst().orElse(null);
    }
}
