package tn.esprit.medivault.dossier.dto;

import java.time.LocalDateTime;

/**
 * Un patient qui a eu au moins une consultation avec le médecin (GET /api/dossiers/medecin/{medecinId}/patients).
 */
public record PatientMedecinResponse(
        String patientId,
        Long dossierId,
        Long nombreConsultations,
        LocalDateTime derniereConsultation
) {}
