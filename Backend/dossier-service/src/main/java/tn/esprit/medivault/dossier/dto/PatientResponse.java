package tn.esprit.medivault.dossier.dto;

/** Un patient qui a un dossier médical (GET /api/dossiers/patients). */
public record PatientResponse(String patientId, Long dossierId) {}
