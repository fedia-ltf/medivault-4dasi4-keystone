package tn.esprit.medivault.medicament;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tn.esprit.medivault.medicament.entities.Attribution;
import tn.esprit.medivault.medicament.entities.Categorie;
import tn.esprit.medivault.medicament.entities.MedicamentSensible;
import tn.esprit.medivault.medicament.entities.StatutSimulation;
import tn.esprit.medivault.medicament.events.QuotaRedistribue;
import tn.esprit.medivault.medicament.events.UtilisateurStatutModifie;
import tn.esprit.medivault.medicament.messaging.StatutUtilisateurListener;
import tn.esprit.medivault.medicament.repositories.SimulationRepository;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// /api/simulations : le simulateur de crise (administrateur seulement).
class SimulationApiTests extends ApiTestBase {

    @Autowired
    private SimulationRepository simulations;
    @Autowired
    private StatutUtilisateurListener listener;

    @BeforeEach
    void viderLesSimulations() {
        simulations.deleteAll();
    }

    private Attribution quotaVendu(String pharmacie, MedicamentSensible m, int quantite, int vendu) {
        Attribution a = quota(pharmacie, m, quantite);
        a.setQuantiteVendue(vendu);
        return attributions.save(a);
    }

    private ResultActions simuler(String json) throws Exception {
        return mvc.perform(post("/api/simulations").header("X-User-Role", "ADMIN").header("X-User-Id", "admin-1")
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long id(ResultActions r) throws Exception {
        return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.resume.id")).longValue();
    }

    @Test
    void reserveALAdministrateur() throws Exception {
        mvc.perform(get("/api/simulations")).andExpect(status().isForbidden());
        mvc.perform(get("/api/simulations").header("X-User-Role", "PHARMACIEN")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("administrateur")));
        mvc.perform(post("/api/simulations").header("X-User-Role", "MEDECIN").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"HAUSSE_DEMANDE\",\"pourcentage\":20}")).andExpect(status().isForbidden());
    }

    @Test
    void hausseDeLaDemande_proposeSansToucherAuxQuotas() throws Exception {
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        Attribution a = quotaVendu("1", m, 50, 45);
        Attribution b = quotaVendu("2", m, 100, 1);

        ResultActions r = simuler("{\"type\":\"HAUSSE_DEMANDE\",\"pourcentage\":50,\"categorie\":\"STUPEFIANT\"}")
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.resume.statut").value("PROPOSEE"))
                .andExpect(jsonPath("$.resume.origine").value("ADMIN"))
                .andExpect(jsonPath("$.resume.creePar").value("admin-1"))
                .andExpect(jsonPath("$.resume.description").value(containsString("50 %")))
                .andExpect(jsonPath("$.resume.quotaTotal").value(150))
                .andExpect(jsonPath("$.lignes", hasSize(2)))
                .andExpect(jsonPath("$.remarques").isArray());
        String corps = r.andReturn().getResponse().getContentAsString();
        List<Integer> proposes = JsonPath.read(corps, "$.lignes[*].quotaPropose");
        assertEquals(150, proposes.stream().mapToInt(Integer::intValue).sum(), "aucune boîte inventée ni perdue");
        int manqueAvant = JsonPath.read(corps, "$.resume.manqueAvant");
        int manqueApres = JsonPath.read(corps, "$.resume.manqueApres");
        assertTrue(manqueApres <= manqueAvant);

        // rien n'est appliqué avant l'approbation
        assertEquals(50, attributions.findById(a.getId()).orElseThrow().getQuantiteAttribuee());
        assertEquals(100, attributions.findById(b.getId()).orElseThrow().getQuantiteAttribuee());
        verify(rabbitTemplate, never()).convertAndSend(eq("medivault.events"), eq("quota.redistribue"), org.mockito.ArgumentMatchers.any(Object.class));
        mvc.perform(get("/api/simulations/en-attente").header("X-User-Role", "ADMIN")).andExpect(jsonPath("$.enAttente").value(1));
    }

    @Test
    void fermeture_lesPatientsVontAilleurs_puisApprobation() throws Exception {
        MedicamentSensible m = medicament("Rivotril 2 mg", Categorie.PSYCHOTROPE);
        Attribution fermee = quotaVendu("1", m, 60, 10);
        Attribution autre = quotaVendu("2", m, 40, 20);

        ResultActions r = simuler("{\"type\":\"FERMETURE_PHARMACIE\",\"pharmacieId\":\"1\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.lignes[?(@.pharmacieId=='1')].fermee").value(contains(true)))
                .andExpect(jsonPath("$.lignes[?(@.pharmacieId=='1')].quotaPropose").value(contains(10)))
                .andExpect(jsonPath("$.lignes[?(@.pharmacieId=='2')].quotaPropose").value(contains(90)));
        long id = id(r);

        mvc.perform(post("/api/simulations/" + id + "/approuver").header("X-User-Role", "ADMIN").header("X-User-Id", "admin-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resume.statut").value("APPROUVEE"))
                .andExpect(jsonPath("$.resume.decidePar").value("admin-1"))
                .andExpect(jsonPath("$.resume.quotasModifies").value(2));

        assertEquals(10, attributions.findById(fermee.getId()).orElseThrow().getQuantiteAttribuee());
        assertEquals(90, attributions.findById(autre.getId()).orElseThrow().getQuantiteAttribuee());

        // un message RabbitMQ par pharmacie dont le quota change (-> notification-service)
        ArgumentCaptor<Object> evenement = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, times(2)).convertAndSend(eq("medivault.events"), eq("quota.redistribue"), evenement.capture());
        QuotaRedistribue q = (QuotaRedistribue) evenement.getAllValues().stream()
                .filter(e -> ((QuotaRedistribue) e).pharmacieId().equals("2")).findFirst().orElseThrow();
        assertEquals(40, q.ancienQuota());
        assertEquals(90, q.nouveauQuota());
        assertEquals("Rivotril 2 mg", q.medicamentNom());

        // une décision ne se prend qu'une fois
        mvc.perform(post("/api/simulations/" + id + "/rejeter").header("X-User-Role", "ADMIN"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(containsString("approuvée")));
    }

    @Test
    void rejeter_neModifieRien() throws Exception {
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        Attribution a = quotaVendu("1", m, 50, 10);
        quotaVendu("2", m, 50, 10);
        long id = id(simuler("{\"type\":\"BAISSE_STOCK\",\"pourcentage\":40,\"medicamentId\":" + m.getId() + "}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resume.description").value(containsString("Subutex 8 mg"))));

        mvc.perform(post("/api/simulations/" + id + "/rejeter").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.resume.statut").value("REJETEE"));
        assertEquals(50, attributions.findById(a.getId()).orElseThrow().getQuantiteAttribuee());
        mvc.perform(get("/api/simulations").header("X-User-Role", "ADMIN"))
                .andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].statut").value("REJETEE"));
        mvc.perform(get("/api/simulations/" + id).header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lignes", hasSize(2)));
    }

    @Test
    void baisseDuStock_respecteLeNouveauTotal() throws Exception {
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        quotaVendu("1", m, 50, 5);
        quotaVendu("2", m, 50, 5);
        String corps = simuler("{\"type\":\"BAISSE_STOCK\",\"pourcentage\":30}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        List<Integer> proposes = JsonPath.read(corps, "$.lignes[*].quotaPropose");
        assertEquals(70, proposes.stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void pharmacieDesactivee_traiteeCommeFermee() throws Exception {
        // en mode simulé, un identifiant qui commence par "off-" est un compte désactivé (user-service)
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        quotaVendu("off-3", m, 30, 5);
        quotaVendu("1", m, 30, 25);
        simuler("{\"type\":\"HAUSSE_DEMANDE\",\"pourcentage\":10}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.lignes[?(@.pharmacieId=='off-3')].fermee").value(contains(true)))
                .andExpect(jsonPath("$.lignes[?(@.pharmacieId=='off-3')].quotaPropose").value(contains(5)))
                .andExpect(jsonPath("$.remarques[*]").value(hasItem(containsString("off-3"))));
    }

    @Test
    void parametresInvalides() throws Exception {
        simuler("{\"pourcentage\":10}").andExpect(status().isBadRequest());
        simuler("{\"type\":\"HAUSSE_DEMANDE\"}").andExpect(status().isConflict());
        simuler("{\"type\":\"BAISSE_STOCK\",\"pourcentage\":95}").andExpect(status().isConflict());
        simuler("{\"type\":\"FERMETURE_PHARMACIE\"}").andExpect(status().isConflict());
        simuler("{\"type\":\"HAUSSE_DEMANDE\",\"pourcentage\":10}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("Aucun quota")));
        simuler("{\"type\":\"HAUSSE_DEMANDE\",\"pourcentage\":10,\"medicamentId\":999}").andExpect(status().isNotFound());
        mvc.perform(get("/api/simulations/999").header("X-User-Role", "ADMIN")).andExpect(status().isNotFound());
    }

    @Test
    void compteDePharmacieDesactive_propositionAutomatique() {
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        quotaVendu("7", m, 40, 10);
        quotaVendu("1", m, 40, 30);

        // un patient désactivé, ou une pharmacie réactivée : rien
        listener.surStatutModifie(new UtilisateurStatutModifie("7", "PATIENT", false, "X"));
        listener.surStatutModifie(new UtilisateurStatutModifie("7", "PHARMACIEN", true, "X"));
        assertEquals(0, simulations.count());

        listener.surStatutModifie(new UtilisateurStatutModifie("7", "PHARMACIEN", false, "Pharmacie du Lac"));
        listener.surStatutModifie(new UtilisateurStatutModifie("7", "PHARMACIEN", false, "Pharmacie du Lac"));   // pas de doublon
        assertEquals(1, simulations.count());
        var s = simulations.findAll().get(0);
        assertEquals(StatutSimulation.PROPOSEE, s.getStatut());
        assertEquals("AUTOMATIQUE", s.getOrigine());
        assertTrue(s.getDescription().contains("Pharmacie du Lac"));

        // pharmacie sans quota ce mois-ci : rien à proposer
        listener.surStatutModifie(new UtilisateurStatutModifie("99", "PHARMACIEN", false, "Y"));
        assertEquals(1, simulations.count());
    }
}
