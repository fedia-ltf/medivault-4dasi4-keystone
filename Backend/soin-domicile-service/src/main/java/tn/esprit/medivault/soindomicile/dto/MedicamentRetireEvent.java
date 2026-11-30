package tn.esprit.medivault.soindomicile.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/**
 * Événement MedicamentRetire (clé medicament.retire), publié par medicament-service quand un médicament
 * est retiré. soin-domicile n'utilise que l'id du médicament et le motif (les autres champs sont ignorés).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MedicamentRetireEvent(Long medicamentId, String medicamentNom, String motif, LocalDateTime date) {
}
