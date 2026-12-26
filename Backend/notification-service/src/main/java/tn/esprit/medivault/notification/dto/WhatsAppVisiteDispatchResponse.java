package tn.esprit.medivault.notification.dto;

public record WhatsAppVisiteDispatchResponse(
        Long visiteId,
        boolean envoye,
        String fournisseur,
        String cible,
        String message
) {
}
