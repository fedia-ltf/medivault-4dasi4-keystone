package tn.esprit.medivault.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tn.esprit.medivault.notification.config.IdentiteJwtService;
import tn.esprit.medivault.notification.config.IdentiteJwtService.IdentiteResolue;
import tn.esprit.medivault.notification.dto.LivraisonNotificationResponse;
import tn.esprit.medivault.notification.dto.NotificationResponse;
import tn.esprit.medivault.notification.dto.NotificationStatsResponse;
import tn.esprit.medivault.notification.dto.WhatsAppVisiteDispatchResponse;
import tn.esprit.medivault.notification.enums.CanalNotification;
import tn.esprit.medivault.notification.enums.CategorieNotification;
import tn.esprit.medivault.notification.messaging.NotificationStreamService;
import tn.esprit.medivault.notification.service.INotificationService;
import tn.esprit.medivault.notification.service.VisiteWhatsAppService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications", description = "API commune centralisée de consultation, gestion et diffusion SSE des notifications")
public class NotificationController {

    private final INotificationService notificationService;
    private final NotificationStreamService notificationStreamService;
    private final IdentiteJwtService identiteJwtService;
    private final VisiteWhatsAppService visiteWhatsAppService;

    @GetMapping("/destinataire/{destinataireId}")
    @Operation(summary = "Lister les notifications d'un utilisateur (filtres optionnels nonLuesSeulement & categorie)")
    public ResponseEntity<List<NotificationResponse>> listerPourDestinataire(
            @PathVariable("destinataireId") String destinataireId,
            @RequestParam(value = "nonLuesSeulement", defaultValue = "false") boolean nonLuesSeulement,
            @RequestParam(value = "categorie", required = false) CategorieNotification categorie,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        verifierAccesDestinataire(destinataireId, identite);
        return ResponseEntity.ok(notificationService.listerPourDestinataire(
                destinataireId, identite.estAdmin(), nonLuesSeulement, categorie));
    }

    @GetMapping("/destinataire/{destinataireId}/historique")
    @Operation(summary = "Consulter l'historique paginé des notifications d'un utilisateur")
    public ResponseEntity<Page<NotificationResponse>> historiquePourDestinataire(
            @PathVariable("destinataireId") String destinataireId,
            @RequestParam(value = "nonLuesSeulement", defaultValue = "false") boolean nonLuesSeulement,
            @RequestParam(value = "categorie", required = false) CategorieNotification categorie,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        verifierAccesDestinataire(destinataireId, identite);
        int pageBornee = Math.max(0, page);
        int tailleBornee = Math.min(Math.max(1, size), 100);
        return ResponseEntity.ok(notificationService.listerHistoriquePourDestinataire(
                destinataireId, identite.estAdmin(), nonLuesSeulement, categorie, PageRequest.of(pageBornee, tailleBornee)));
    }

    @GetMapping("/destinataire/{destinataireId}/compteur")
    @Operation(summary = "Compter le total et les notifications non lues d'un utilisateur")
    public ResponseEntity<NotificationStatsResponse> getStatistiques(
            @PathVariable("destinataireId") String destinataireId,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        verifierAccesDestinataire(destinataireId, identite);
        return ResponseEntity.ok(notificationService.getStatistiques(destinataireId, identite.estAdmin()));
    }

    @GetMapping("/moi")
    @Operation(summary = "Lister les notifications de l'utilisateur connecté (identité résolue depuis le jeton JWT)")
    public ResponseEntity<List<NotificationResponse>> listerMesNotifications(
            @RequestParam(value = "nonLuesSeulement", defaultValue = "false") boolean nonLuesSeulement,
            @RequestParam(value = "categorie", required = false) CategorieNotification categorie,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        return ResponseEntity.ok(notificationService.listerPourDestinataire(
                identite.userId(), identite.estAdmin(), nonLuesSeulement, categorie));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter le détail d'une notification")
    public ResponseEntity<NotificationResponse> trouverParId(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        return ResponseEntity.ok(notificationService.trouverParId(id, identite.userId(), identite.estAdmin()));
    }

    @PatchMapping("/{id}/lue")
    @Operation(summary = "Marquer une notification comme lue")
    public ResponseEntity<NotificationResponse> marquerLue(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        return ResponseEntity.ok(notificationService.marquerLue(id, identite.userId(), identite.estAdmin()));
    }

    @PatchMapping("/destinataire/{destinataireId}/toutes-lues")
    @Operation(summary = "Marquer toutes les notifications d'un utilisateur comme lues")
    public ResponseEntity<Map<String, Integer>> marquerToutesLues(
            @PathVariable("destinataireId") String destinataireId,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        verifierAccesDestinataire(destinataireId, identite);
        int nb = notificationService.marquerToutesLues(destinataireId, identite.estAdmin());
        return ResponseEntity.ok(Map.of("marqueesLues", nb));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Supprimer une notification")
    public ResponseEntity<Void> supprimer(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        notificationService.supprimer(id, identite.userId(), identite.estAdmin());
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    @Operation(summary = "Vue d'administration et audit global des notifications (rôle ADMIN requis)")
    public ResponseEntity<List<NotificationResponse>> listerAdmin(
            @RequestParam(value = "destinataireId", required = false) String destinataireId,
            @RequestParam(value = "categorie", required = false) CategorieNotification categorie,
            @RequestParam(value = "typeEvenement", required = false) String typeEvenement,
            @RequestParam(value = "lue", required = false) Boolean lue,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        if (!identite.estAdmin()) {
            throw new AccessDeniedException("Consultation globale réservée aux administrateurs.");
        }
        return ResponseEntity.ok(notificationService.listerAdmin(destinataireId, categorie, typeEvenement, lue));
    }

    @GetMapping("/{id}/livraisons")
    @Operation(summary = "Consulter l'état de livraison par canal (WEB, EMAIL, WHATSAPP) d'une notification")
    public ResponseEntity<List<LivraisonNotificationResponse>> listerLivraisons(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        return ResponseEntity.ok(notificationService.listerLivraisons(id, identite.userId(), identite.estAdmin()));
    }

    @PostMapping("/{id}/livraisons/{canal}/relancer")
    @Operation(summary = "Relancer manuellement la livraison d'une notification sur un canal (WEB, EMAIL, WHATSAPP)")
    public ResponseEntity<LivraisonNotificationResponse> relancerLivraison(
            @PathVariable("id") Long id,
            @PathVariable("canal") CanalNotification canal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        return ResponseEntity.ok(notificationService.relancerLivraison(id, canal, identite.userId(), identite.estAdmin()));
    }

    @PostMapping("/whatsapp/visite/{visiteId}")
    @Operation(summary = "Envoyer manuellement la notification WhatsApp (+ fiche PDF) à l'infirmier via notification-service")
    public ResponseEntity<WhatsAppVisiteDispatchResponse> envoyerWhatsAppVisite(
            @PathVariable("visiteId") Long visiteId,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        boolean estPharmacienJwt = authentication != null && authentication.getAuthorities() != null
                && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_PHARMACIEN".equalsIgnoreCase(a.getAuthority())
                        || "PHARMACIEN".equalsIgnoreCase(a.getAuthority()));
        boolean estPharmacienHeader = authentication == null && "PHARMACIEN".equalsIgnoreCase(headerUserRole);
        if (identite == null || (!identite.estAdmin() && !estPharmacienJwt && !estPharmacienHeader)) {
            throw new AccessDeniedException("Seul un pharmacien ou administrateur peut déclencher cet envoi WhatsApp.");
        }
        return ResponseEntity.ok(visiteWhatsAppService.envoyerPourVisite(visiteId));
    }

    @GetMapping(value = "/stream/{destinataireId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Flux temps réel (SSE) des notifications pour Angular")
    public SseEmitter stream(
            @PathVariable("destinataireId") String destinataireId,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        verifierAccesDestinataire(destinataireId, identite);
        return notificationStreamService.abonner(destinataireId, identite.estAdmin());
    }

    private void verifierAccesDestinataire(String destinataireId, IdentiteResolue identite) {
        if (identite == null || identite.userId() == null || identite.userId().isBlank()) {
            throw new AccessDeniedException("Identité utilisateur requise.");
        }
        if (identite.estAdmin()) {
            return;
        }
        if (!identite.userId().equalsIgnoreCase(destinataireId)) {
            throw new AccessDeniedException("Vous ne pouvez accéder qu'à vos propres notifications.");
        }
    }
}
