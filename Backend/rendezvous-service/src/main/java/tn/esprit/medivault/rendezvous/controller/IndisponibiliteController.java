package tn.esprit.medivault.rendezvous.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.medivault.rendezvous.dto.IndisponibiliteRequest;
import tn.esprit.medivault.rendezvous.dto.IndisponibiliteResponse;
import tn.esprit.medivault.rendezvous.dto.RendezVousResponse;
import tn.esprit.medivault.rendezvous.service.IIndisponibiliteService;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/rendezvous/indisponibilites")
@RequiredArgsConstructor
@Tag(name = "Smart Availability", description = "Gestion intelligente des indisponibilités des professionnels")
public class IndisponibiliteController {

    private final IIndisponibiliteService indisponibiliteService;

    @GetMapping("/apercu-impactes")
    @Operation(summary = "Prévisualiser les rendez-vous confirmés impactés avant de créer une indisponibilité")
    public ResponseEntity<List<RendezVousResponse>> apercuImpactes(
            @RequestParam("professionnelId") String professionnelId,
            @RequestParam("dateDebut") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateDebut,
            @RequestParam("dateFin") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateFin,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(indisponibiliteService.apercuRendezVousImpactes(
                professionnelId, dateDebut, dateFin, userId, userRole));
    }

    @PostMapping
    @Operation(summary = "Déclarer une indisponibilité (bloque les créneaux et marque les RDV confirmés A_REPROGRAMMER)")
    public ResponseEntity<IndisponibiliteResponse> creer(
            @Valid @RequestBody IndisponibiliteRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(indisponibiliteService.creerIndisponibilite(request, userId, userRole));
    }

    @GetMapping("/professionnel/{id}")
    @Operation(summary = "Lister les indisponibilités d'un professionnel (actives, terminées, annulées)")
    public ResponseEntity<List<IndisponibiliteResponse>> listerParProfessionnel(
            @PathVariable("id") String id,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(indisponibiliteService.getIndisponibilitesProfessionnel(id, userId, userRole));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifier une indisponibilité active")
    public ResponseEntity<IndisponibiliteResponse> modifier(
            @PathVariable("id") Long id,
            @Valid @RequestBody IndisponibiliteRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(indisponibiliteService.modifierIndisponibilite(id, request, userId, userRole));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Annuler une indisponibilité future et libérer les créneaux vers la réservation / Smart Waitlist")
    public ResponseEntity<IndisponibiliteResponse> annuler(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(indisponibiliteService.annulerIndisponibilite(id, userId, userRole));
    }

    @GetMapping("/{id}/rendezvous-impactes")
    @Operation(summary = "Consulter les rendez-vous impactés par une indisponibilité")
    public ResponseEntity<List<RendezVousResponse>> getRendezVousImpactes(
            @PathVariable("id") Long id,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {

        return ResponseEntity.ok(indisponibiliteService.getRendezVousImpactes(id, userId, userRole));
    }
}
