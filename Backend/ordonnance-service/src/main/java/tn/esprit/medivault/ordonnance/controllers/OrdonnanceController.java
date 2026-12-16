package tn.esprit.medivault.ordonnance.controllers;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tn.esprit.medivault.ordonnance.clients.UserClient;
import tn.esprit.medivault.ordonnance.dto.UtilisateurDTO;
import tn.esprit.medivault.ordonnance.services.OrdonnancePdfService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tn.esprit.medivault.ordonnance.dto.AnnulationRequestDTO;
import tn.esprit.medivault.ordonnance.dto.OrdonnanceRequestDTO;
import tn.esprit.medivault.ordonnance.dto.OrdonnanceResponseDTO;
import tn.esprit.medivault.ordonnance.entity.StatutOrdonnance;
import tn.esprit.medivault.ordonnance.services.OrdonnanceService;

import java.util.List;

@RestController
@RequestMapping("/api/ordonnances")
public class OrdonnanceController {
    private final OrdonnanceService service;
    private final OrdonnancePdfService pdfService;
    private final UserClient userClient;

    public OrdonnanceController(OrdonnanceService service, OrdonnancePdfService pdfService, UserClient userClient) {
        this.service = service;
        this.pdfService = pdfService;
        this.userClient = userClient;
    }

    /** PDF de l'ordonnance (le même que celui envoyé au patient par e-mail à la création). */
    @GetMapping(value = "/{ordonnanceId}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@PathVariable Long ordonnanceId) {
        OrdonnanceResponseDTO o = service.findById(ordonnanceId);
        UtilisateurDTO patient = userClient.trouver(o.getPatientId());
        byte[] pdf = pdfService.generer(o, patient == null ? o.getPatientId() : patient.nomComplet(),
                patient == null ? null : patient.email(), nom(o.getMedecinId()));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"ordonnance-" + o.getCode() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    private String nom(String utilisateurId) {
        UtilisateurDTO u = userClient.trouver(utilisateurId);
        return u == null ? utilisateurId : u.nomComplet();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrdonnanceResponseDTO creer(@RequestBody OrdonnanceRequestDTO request) {
        return service.creer(request);
    }

    @GetMapping
    public List<OrdonnanceResponseDTO> trouverToutes() {
        return service.findAll();
    }

    @GetMapping("/patients/search")
    public List<String> rechercherPatients(@RequestParam(defaultValue = "") String q) {
        return service.findPatientIds(q);
    }

    @PutMapping("/{ordonnanceId}")
    public OrdonnanceResponseDTO modifier(@PathVariable Long ordonnanceId,
                                          @RequestBody OrdonnanceRequestDTO request) {
        return service.modifier(ordonnanceId, request);
    }

    /** Annulation par le médecin (publie OrdonnanceAnnulee). Le médecin connecté vient du JWT (Gateway). */
    @PutMapping("/{ordonnanceId}/annuler")
    public OrdonnanceResponseDTO annuler(@PathVariable Long ordonnanceId,
                                         @RequestBody(required = false) AnnulationRequestDTO request,
                                         @RequestHeader(value = "X-User-Id", required = false) String userId,
                                         @RequestHeader(value = "X-User-Role", required = false) String role) {
        String medecinId = "MEDECIN".equalsIgnoreCase(role) ? userId : null;
        return service.annuler(ordonnanceId, medecinId, request == null ? null : request.motif());
    }

    @DeleteMapping("/{ordonnanceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long ordonnanceId) {
        service.supprimer(ordonnanceId);
    }

    // Utilisé par soin-domicile-service (OpenFeign) : l'ordonnance d'un plan de soin
    @GetMapping("/{ordonnanceId}")
    public OrdonnanceResponseDTO trouverParId(@PathVariable Long ordonnanceId) {
        return service.findById(ordonnanceId);
    }

    @GetMapping("/code/{code}")
    public OrdonnanceResponseDTO trouverParCode(@PathVariable String code) {
        return service.findByCode(code);
    }

    @GetMapping("/patient/{patientId}")
    public List<OrdonnanceResponseDTO> trouverParPatient(@PathVariable String patientId) {
        return service.findByPatient(patientId);
    }

    @GetMapping("/medicament/{medicamentId}")
    public List<OrdonnanceResponseDTO> trouverParMedicament(
            @PathVariable Long medicamentId,
            @RequestParam StatutOrdonnance statut) {
        return service.findByMedicamentEtStatut(medicamentId, statut);
    }

    @PatchMapping("/{ordonnanceId}/delivree")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void marquerDelivree(@PathVariable Long ordonnanceId) {
        service.marquerDelivree(ordonnanceId);
    }

    @PatchMapping("/{ordonnanceId}/statut")
    public OrdonnanceResponseDTO modifierStatut(@PathVariable Long ordonnanceId,
                                                  @RequestParam StatutOrdonnance statut) {
        return service.modifierStatut(ordonnanceId, statut);
    }
}
