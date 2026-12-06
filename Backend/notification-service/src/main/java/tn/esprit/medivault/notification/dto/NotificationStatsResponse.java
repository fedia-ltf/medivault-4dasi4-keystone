package tn.esprit.medivault.notification.dto;

public record NotificationStatsResponse(
        String destinataireId,
        long total,
        long nonLues,
        long critiquesNonLues
) {
}
