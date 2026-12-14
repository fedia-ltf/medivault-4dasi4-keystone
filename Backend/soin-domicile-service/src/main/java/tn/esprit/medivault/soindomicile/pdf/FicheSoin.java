package tn.esprit.medivault.soindomicile.pdf;

import java.time.LocalDateTime;

/**
 * Tout ce qu'affiche la fiche de soin envoyée à l'infirmier (noms déjà résolus auprès des autres services).
 * Les champs absents sont null : la fiche les remplace par « — » ou masque le bloc.
 */
public record FicheSoin(
        Long visiteId,
        LocalDateTime date,
        String statut,
        String typeSoin,
        String medicament,
        String dose,
        String posologie,
        String ordonnanceCode,
        boolean medicamentSensible,
        String patientNom,
        String patientTelephone,
        String patientEmail,
        String adresse,
        Double latitude,
        Double longitude,
        String infirmierNom,
        String infirmierTelephone,
        String pharmacieNom,
        String pharmacieAdresse,
        String pharmacieTelephone,
        String pharmacieEmail,
        String medecinNom,
        String frequence,
        String seuilAlerte
) {

    /** « VIS-2026-0012 » */
    public String reference() {
        int annee = date != null ? date.getYear() : LocalDateTime.now().getYear();
        return "VIS-" + annee + "-" + String.format("%04d", visiteId == null ? 0 : visiteId);
    }

    /** Lien Google Maps vers la position GPS du patient, ou null. */
    public String lienCarte() {
        return latitude != null && longitude != null ? "https://www.google.com/maps?q=" + latitude + "," + longitude : null;
    }
}
