package tn.esprit.medivault.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tn.esprit.medivault.notification.config.IdentiteJwtService;
import tn.esprit.medivault.notification.config.IdentiteJwtService.IdentiteResolue;
import tn.esprit.medivault.notification.dto.PreferenceNotificationRequest;
import tn.esprit.medivault.notification.dto.PreferenceNotificationResponse;
import tn.esprit.medivault.notification.service.PreferenceNotificationService;

import java.util.List;

@RestController
@RequestMapping("/api/notifications/preferences")
@RequiredArgsConstructor
@Tag(name = "Préférences de notifications", description = "Gestion des canaux activés (WEB, EMAIL, WHATSAPP) et du consentement WhatsApp")
public class PreferenceNotificationController {

    private final PreferenceNotificationService preferenceService;
    private final IdentiteJwtService identiteJwtService;

    @GetMapping("/moi")
    @Operation(summary = "Consulter mes préférences de notification")
    public ResponseEntity<List<PreferenceNotificationResponse>> mesPreferences(
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        exigerIdentite(identite);
        return ResponseEntity.ok(preferenceService.listerPourUtilisateur(identite.userId()));
    }

    @GetMapping("/{utilisateurId}")
    @Operation(summary = "Consulter les préférences de notification d'un utilisateur")
    public ResponseEntity<List<PreferenceNotificationResponse>> lister(
            @PathVariable("utilisateurId") String utilisateurId,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        verifierAcces(utilisateurId, identite);
        return ResponseEntity.ok(preferenceService.listerPourUtilisateur(utilisateurId));
    }

    @PutMapping("/{utilisateurId}")
    @Operation(summary = "Créer ou mettre à jour les préférences de notification (global '*' ou par type d'événement)")
    public ResponseEntity<PreferenceNotificationResponse> enregistrer(
            @PathVariable("utilisateurId") String utilisateurId,
            @Valid @RequestBody PreferenceNotificationRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerUserRole,
            Authentication authentication) {

        IdentiteResolue identite = identiteJwtService.resoudre(authentication, headerUserId, headerUserRole);
        verifierAcces(utilisateurId, identite);
        return ResponseEntity.ok(preferenceService.enregistrer(utilisateurId, request));
    }

    private void exigerIdentite(IdentiteResolue identite) {
        if (identite == null || identite.userId() == null || identite.userId().isBlank()) {
            throw new AccessDeniedException("Identité utilisateur requise.");
        }
    }

    private void verifierAcces(String utilisateurId, IdentiteResolue identite) {
        exigerIdentite(identite);
        if (!identite.estAdmin() && !identite.userId().equalsIgnoreCase(utilisateurId)) {
            throw new AccessDeniedException("Vous ne pouvez modifier que vos propres préférences de notification.");
        }
    }
}
