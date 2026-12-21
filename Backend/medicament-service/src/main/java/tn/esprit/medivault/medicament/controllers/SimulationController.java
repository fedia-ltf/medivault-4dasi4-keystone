package tn.esprit.medivault.medicament.controllers;

import tn.esprit.medivault.medicament.config.Identite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tn.esprit.medivault.medicament.dto.SimulationDtos;
import tn.esprit.medivault.medicament.exceptions.AccesRefuseException;
import tn.esprit.medivault.medicament.services.SimulationService;

import java.util.List;

// SIMULATEUR DE CRISE (administrateur seulement) : tester un scénario, voir qui va manquer, proposer une
// redistribution des quotas, puis l'approuver ou la rejeter.
// Le rôle vient de l'en-tête X-User-Role, posé par la Gateway à partir du jeton Keycloak (le client ne peut pas le choisir).
@RestController
@RequestMapping("/api/simulations")
@RequiredArgsConstructor
@Tag(name = "Simulateur de crise", description = "Administrateur : scénario de crise, redistribution des quotas proposée, approbation")
public class SimulationController {

    private static final String ROLE = "X-User-Role";
    private static final String UTILISATEUR = "X-User-Id";

    private final SimulationService service;

    @PostMapping
    @Operation(summary = "Simuler un scénario (aucun quota n'est modifié : la proposition attend une décision)")
    public ResponseEntity<SimulationDtos.Detail> simuler(@Valid @RequestBody SimulationDtos.Requete requete,
                                                         @Parameter(hidden = true) @RequestHeader(value = ROLE, required = false) String role,
                                                         @Parameter(hidden = true) @RequestHeader(value = UTILISATEUR, required = false) String admin) {
        exigerAdmin(role);
        SimulationDtos.Detail d = service.simuler(requete, nom(admin));
        return ResponseEntity.created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(d.resume().id()).toUri())
                .body(d);
    }

    @GetMapping
    @Operation(summary = "Historique des simulations, la plus récente d'abord")
    public List<SimulationDtos.Resume> lister(@Parameter(hidden = true) @RequestHeader(value = ROLE, required = false) String role) {
        exigerAdmin(role);
        return service.lister();
    }

    @GetMapping("/en-attente")
    @Operation(summary = "Nombre de propositions en attente de décision (pastille du bouton du simulateur)")
    public SimulationDtos.EnAttente enAttente(@Parameter(hidden = true) @RequestHeader(value = ROLE, required = false) String role) {
        exigerAdmin(role);
        return service.enAttente();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Détail d'une simulation : résumé, remarques et une ligne par quota")
    public SimulationDtos.Detail obtenir(@PathVariable Long id,
                                         @Parameter(hidden = true) @RequestHeader(value = ROLE, required = false) String role) {
        exigerAdmin(role);
        return service.obtenir(id);
    }

    @PostMapping("/{id}/approuver")
    @Operation(summary = "Approuver : les quotas proposés sont appliqués et chaque pharmacie concernée est prévenue (RabbitMQ)")
    public SimulationDtos.Detail approuver(@PathVariable Long id,
                                           @Parameter(hidden = true) @RequestHeader(value = ROLE, required = false) String role,
                                           @Parameter(hidden = true) @RequestHeader(value = UTILISATEUR, required = false) String admin) {
        exigerAdmin(role);
        return service.approuver(id, nom(admin));
    }

    @PostMapping("/{id}/rejeter")
    @Operation(summary = "Rejeter : aucun quota n'est modifié")
    public SimulationDtos.Detail rejeter(@PathVariable Long id,
                                         @Parameter(hidden = true) @RequestHeader(value = ROLE, required = false) String role,
                                         @Parameter(hidden = true) @RequestHeader(value = UTILISATEUR, required = false) String admin) {
        exigerAdmin(role);
        return service.rejeter(id, nom(admin));
    }

    private static void exigerAdmin(String role) {
        role = Identite.role(role);
        if (role == null || !"ADMIN".equalsIgnoreCase(role.trim())) {
            throw new AccesRefuseException("Le simulateur de crise est réservé à l'administrateur.");
        }
    }

    private static String nom(String admin) {
        return admin == null || admin.isBlank() ? "admin" : admin.trim();
    }
}
