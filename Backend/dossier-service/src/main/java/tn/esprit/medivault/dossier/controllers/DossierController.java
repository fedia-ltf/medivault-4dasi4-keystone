package tn.esprit.medivault.dossier.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.medivault.dossier.dto.*;
import tn.esprit.medivault.dossier.services.ConsultationPdfService;
import tn.esprit.medivault.dossier.services.DossierService;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/dossiers")
@RequiredArgsConstructor
@Tag(name = "Dossiers")
public class DossierController {

    private final DossierService dossierService;
    private final ConsultationPdfService consultationPdfService;

    @PutMapping("/{id}/informations-medicales")
    @Operation(summary = "Groupe sanguin, allergies et antécédents (médecin avec un accès ACTIF au dossier)")
    @ApiResponse(responseCode = "200", description = "Dossier mis à jour")
    @ApiResponse(responseCode = "403", description = "Pas un médecin actif, ou pas d'accès actif à ce dossier")
    @ApiResponse(responseCode = "404", description = "Dossier introuvable")
    public ResponseEntity<DossierResponse> modifierInformationsMedicales(@PathVariable Long id,
                                                                         @Valid @RequestBody InformationsMedicalesRequest req) {
        return ResponseEntity.ok(dossierService.modifierInformationsMedicales(id, req));
    }

    @GetMapping("/patient/{patientId}")
    @Operation(summary = "Récupérer le dossier complet d'un patient")
    @ApiResponse(responseCode = "200", description = "Dossier trouvé")
    @ApiResponse(responseCode = "404", description = "Dossier introuvable")
    public ResponseEntity<DossierResponse> getDossier(@PathVariable String patientId) {
        DossierResponse resp = dossierService.getDossierByPatientId(patientId);
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/{id}/consultations")
    @Operation(summary = "Lister les consultations d'un dossier (paginé + filtres optionnels)")
    @ApiResponse(responseCode = "200", description = "Page de consultations retournée")
    @ApiResponse(responseCode = "400", description = "Paramètres invalides (ex. du > au)")
    @ApiResponse(responseCode = "404", description = "Dossier introuvable")
    public ResponseEntity<PageResponse<ConsultationResponse>> listerConsultations(
            @PathVariable Long id,
            @Parameter(description = "Numéro de page (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Taille de page (max 100)") @RequestParam(defaultValue = "10") int size,
            @Parameter(description = "Filtrer par medecinId") @RequestParam(required = false) String medecinId,
            @Parameter(description = "Date de début (ISO : yyyy-MM-dd)") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @Parameter(description = "Date de fin inclusive (ISO : yyyy-MM-dd)") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {

        PageResponse<ConsultationResponse> resp = dossierService.listerConsultations(
                id, medecinId, du, au, PageRequest.of(page, Math.min(size, 100)));
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/patient/{patientId}/consultations/export")
    @Operation(summary = "Télécharger les consultations d'un patient au format PDF")
    @ApiResponse(responseCode = "200", description = "PDF généré")
    @ApiResponse(responseCode = "400", description = "Paramètres de filtre invalides")
    @ApiResponse(responseCode = "404", description = "Dossier introuvable")
    public ResponseEntity<byte[]> exportPdf(
            @PathVariable String patientId,
            @RequestParam(required = false) String medecinId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {

        byte[] pdf = consultationPdfService.genererPdf(patientId, medecinId, du, au);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("consultations-" + patientId + ".pdf").build());
        return ResponseEntity.ok().headers(headers).body(pdf);
    }

    @PostMapping("/{id}/consultations")
    @Operation(summary = "Ajouter une consultation au dossier")
    @ApiResponse(responseCode = "201", description = "Consultation créée")
    @ApiResponse(responseCode = "400", description = "Requête invalide")
    @ApiResponse(responseCode = "403", description = "Accès refusé")
    @ApiResponse(responseCode = "404", description = "Dossier introuvable")
    public ResponseEntity<ConsultationResponse> addConsultation(
            @PathVariable Long id,
            @Valid @RequestBody ConsultationRequest request) {
        ConsultationResponse resp = dossierService.ajouterConsultation(id, request);
        return ResponseEntity.status(201).body(resp);
    }

    @PutMapping("/{id}/consultations/{consultationId}")
    @Operation(summary = "Modifier une consultation existante")
    @ApiResponse(responseCode = "200", description = "Consultation modifiée")
    @ApiResponse(responseCode = "400", description = "Requête invalide")
    @ApiResponse(responseCode = "403", description = "Accès refusé")
    @ApiResponse(responseCode = "404", description = "Dossier ou consultation introuvable")
    public ResponseEntity<ConsultationResponse> updateConsultation(
            @PathVariable Long id,
            @PathVariable Long consultationId,
            @Valid @RequestBody ConsultationUpdateRequest request) {
        ConsultationResponse resp = dossierService.modifierConsultation(id, consultationId, request);
        return ResponseEntity.ok(resp);
    }

    @DeleteMapping("/{id}/consultations/{consultationId}")
    @Operation(summary = "Supprimer une consultation du dossier")
    @ApiResponse(responseCode = "204", description = "Consultation supprimée")
    @ApiResponse(responseCode = "403", description = "Accès refusé")
    @ApiResponse(responseCode = "404", description = "Dossier ou consultation introuvable")
    public ResponseEntity<Void> deleteConsultation(
            @PathVariable Long id,
            @PathVariable Long consultationId,
            @RequestParam String medecinId) {
        dossierService.supprimerConsultation(id, consultationId, medecinId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/patients")
    @Operation(summary = "Tous les patients ayant un dossier médical")
    @ApiResponse(responseCode = "200", description = "Liste des patients, triée par identifiant")
    public ResponseEntity<List<PatientResponse>> tousLesPatients() {
        return ResponseEntity.ok(dossierService.tousLesPatients());
    }

    @GetMapping("/medecin/{medecinId}/patients")
    @Operation(summary = "Patients ayant eu au moins une consultation avec ce médecin")
    @ApiResponse(responseCode = "200", description = "Liste des patients (vide si aucune consultation)")
    public ResponseEntity<List<PatientMedecinResponse>> patientsDuMedecin(@PathVariable String medecinId) {
        return ResponseEntity.ok(dossierService.patientsDuMedecin(medecinId));
    }

    @GetMapping("/patient/{patientId}/allergies")
    @Operation(summary = "Obtenir les allergies d'un patient")
    @ApiResponse(responseCode = "200", description = "Allergies retournées")
    @ApiResponse(responseCode = "404", description = "Dossier introuvable")
    public ResponseEntity<AllergiesResponse> getAllergies(@PathVariable String patientId) {
        AllergiesResponse resp = dossierService.getAllergies(patientId);
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/patient/{patientId}/acces")
    @Operation(summary = "Vérifier l'accès d'un professionnel au dossier d'un patient")
    @ApiResponse(responseCode = "200", description = "Justification d'accès retournée (autorise=false si le patient n'a pas encore de dossier)")
    public ResponseEntity<AccesJustificationResponse> verifierAcces(
            @PathVariable String patientId,
            @RequestParam String professionnelId) {
        AccesJustificationResponse resp = dossierService.verifierAcces(patientId, professionnelId);
        return ResponseEntity.ok(resp);
    }

    @PatchMapping("/{id}/acces/{professionnelId}")
    @Operation(summary = "Retirer l'accès d'un professionnel au dossier")
    @ApiResponse(responseCode = "200", description = "Accès retiré")
    @ApiResponse(responseCode = "404", description = "Dossier ou accès introuvable")
    public ResponseEntity<AccesResponse> retirerAcces(
            @PathVariable Long id,
            @PathVariable String professionnelId) {
        AccesResponse resp = dossierService.retirerAcces(id, professionnelId);
        return ResponseEntity.ok(resp);
    }
}
