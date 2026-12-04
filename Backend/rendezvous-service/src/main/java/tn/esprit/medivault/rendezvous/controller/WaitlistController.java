package tn.esprit.medivault.rendezvous.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tn.esprit.medivault.rendezvous.dto.CreneauIndisponibleResponse;
import tn.esprit.medivault.rendezvous.dto.DemandeAttenteRequest;
import tn.esprit.medivault.rendezvous.dto.DemandeAttenteResponse;
import tn.esprit.medivault.rendezvous.dto.NotificationAttenteResponse;
import tn.esprit.medivault.rendezvous.dto.RendezVousResponse;
import tn.esprit.medivault.rendezvous.messaging.WaitlistNotificationStreamService;
import tn.esprit.medivault.rendezvous.service.IWaitlistService;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/rendezvous/waitlist")
@RequiredArgsConstructor
@Tag(name = "Smart Waitlist", description = "Liste d'attente intelligente avec préférences de disponibilité")
public class WaitlistController {

    private final IWaitlistService waitlistService;
    private final WaitlistNotificationStreamService notificationStreamService;

    @GetMapping("/indisponibles")
    @Operation(summary = "Lister uniquement les créneaux de 30 min non disponibles (les créneaux déjà libres sont exclus)")
    public ResponseEntity<List<CreneauIndisponibleResponse>> getCreneauxIndisponibles(
            @RequestParam("professionnelId") String professionnelId,
            @RequestParam(value = "dateDebut", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam(value = "dateFin", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {

        return ResponseEntity.ok(waitlistService.getCreneauxIndisponibles(professionnelId, dateDebut, dateFin));
    }

    @PostMapping
    @Operation(summary = "Rejoindre la liste d'attente avec ses préférences de disponibilité")
    public ResponseEntity<DemandeAttenteResponse> rejoindre(
            @Valid @RequestBody DemandeAttenteRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        if (userRole != null && !"PATIENT".equalsIgnoreCase(userRole) && !"ADMIN".equalsIgnoreCase(userRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Seul un patient peut s'inscrire en liste d'attente");
        }
        if (userId != null && "PATIENT".equalsIgnoreCase(userRole) && !userId.equalsIgnoreCase(request.getPatientId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Un patient ne peut créer une demande que pour son propre compte");
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(waitlistService.rejoindreWaitlist(request));
    }

    @GetMapping("/patient/{patientId}")
    @Operation(summary = "Lister les demandes d'attente d'un patient")
    public ResponseEntity<List<DemandeAttenteResponse>> getDemandesPatient(
            @PathVariable("patientId") String patientId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        if (userId != null && "PATIENT".equalsIgnoreCase(userRole) && !userId.equalsIgnoreCase(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé aux demandes d'un autre patient");
        }
        return ResponseEntity.ok(waitlistService.getDemandesPatient(patientId));
    }

    @GetMapping("/professionnel/{professionnelId}")
    @Operation(summary = "Consulter les demandes d'attente actives liées à un professionnel")
    public ResponseEntity<List<DemandeAttenteResponse>> getDemandesProfessionnel(
            @PathVariable("professionnelId") String professionnelId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        if (userRole != null && "PATIENT".equalsIgnoreCase(userRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès réservé aux professionnels et administrateurs");
        }
        if (userId != null && !"ADMIN".equalsIgnoreCase(userRole) && !userId.equalsIgnoreCase(professionnelId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Vous ne pouvez consulter que les demandes liées à votre activité");
        }
        return ResponseEntity.ok(waitlistService.getDemandesProfessionnel(professionnelId));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter une demande d'attente par identifiant")
    public ResponseEntity<DemandeAttenteResponse> getDemande(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(waitlistService.getDemandeById(id, userId, userRole));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifier les préférences d'une demande EN_ATTENTE")
    public ResponseEntity<DemandeAttenteResponse> modifier(
            @PathVariable("id") Long id,
            @Valid @RequestBody DemandeAttenteRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(waitlistService.modifierDemande(id, request, userId, userRole));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Annuler définitivement une demande d'attente (statut ANNULEE)")
    public ResponseEntity<DemandeAttenteResponse> annuler(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(waitlistService.annulerDemande(id, userId, userRole));
    }

    @PostMapping("/{id}/accepter")
    @Operation(summary = "Accepter la proposition active et confirmer le rendez-vous")
    public ResponseEntity<RendezVousResponse> accepter(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(waitlistService.accepterProposition(id, userId, userRole));
    }

    @PostMapping("/{id}/refuser")
    @Operation(summary = "Refuser la proposition active (demande maintenue EN_ATTENTE, créneau proposé au suivant)")
    public ResponseEntity<DemandeAttenteResponse> refuser(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(waitlistService.refuserProposition(id, userId, userRole));
    }

    @GetMapping("/notifications/patient/{patientId}")
    @Operation(summary = "Consulter les notifications Smart Waitlist d'un patient")
    public ResponseEntity<List<NotificationAttenteResponse>> getNotifications(
            @PathVariable("patientId") String patientId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        if (userId != null && "PATIENT".equalsIgnoreCase(userRole) && !userId.equalsIgnoreCase(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé");
        }
        return ResponseEntity.ok(waitlistService.getNotificationsPatient(patientId));
    }

    @PatchMapping("/notifications/{id}/lue")
    @Operation(summary = "Marquer une notification comme lue")
    public ResponseEntity<NotificationAttenteResponse> marquerLue(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "En-tête X-User-Id requis");
        }
        return ResponseEntity.ok(waitlistService.marquerNotificationLue(id, userId));
    }

    @GetMapping(value = "/stream/{patientId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Flux SSE temps réel des propositions Smart Waitlist pour un patient")
    public SseEmitter streamNotifications(
            @PathVariable("patientId") String patientId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        if (userId != null && "PATIENT".equalsIgnoreCase(userRole) && !userId.equalsIgnoreCase(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé");
        }
        return notificationStreamService.abonner(patientId);
    }
}
