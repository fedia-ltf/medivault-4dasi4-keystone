package tn.esprit.medivault.medicament.events;

import java.time.LocalDateTime;

// Événement publié quand l'administrateur retire un médicament du marché (clé medicament.retire).
// Contrat attendu par soin-domicile-service (RG8 : les injections prévues avec ce médicament sont annulées).
public record MedicamentRetire(Long medicamentId, String medicamentNom, String motif, LocalDateTime date) {
}
