package tn.esprit.medivault.notification.event;

public record RendezVousAnnuleEvent(
        Long rendezVousId,
        String patientId,
        String professionnelId,
        String typeProfessionnel,
        Long analyseId
) {
}
