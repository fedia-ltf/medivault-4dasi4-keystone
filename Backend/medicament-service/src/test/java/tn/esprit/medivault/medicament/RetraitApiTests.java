package tn.esprit.medivault.medicament;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import tn.esprit.medivault.medicament.entities.Attribution;
import tn.esprit.medivault.medicament.entities.Categorie;
import tn.esprit.medivault.medicament.entities.MedicamentSensible;
import tn.esprit.medivault.medicament.entities.StatutAttribution;
import tn.esprit.medivault.medicament.events.MedicamentRetire;

import java.time.YearMonth;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// POST /api/medicaments-sensibles/{id}/retrait : retrait du marché (administrateur)
// -> quotas suspendus, plus de vente ni de quota, événement medicament.retire pour soin-domicile (RG8).
class RetraitApiTests extends ApiTestBase {

    private static final String MOTIF = "{\"motif\":\"Rappel de lot n° 2412\"}";

    private org.springframework.test.web.servlet.ResultActions retirer(Long id, String role, String corps) throws Exception {
        var requete = post("/api/medicaments-sensibles/" + id + "/retrait").contentType(MediaType.APPLICATION_JSON).content(corps);
        return mvc.perform(role == null ? requete : requete.header("X-User-Role", role));
    }

    @Test
    void retrait_suspendLesQuotasEtPrevientSoinDomicile() throws Exception {
        MedicamentSensible m = medicament("Morphine 10 mg", Categorie.STUPEFIANT);
        Attribution ceMois = quota("1", m, 50);
        Attribution moisPasse = attributions.save(Attribution.builder().pharmacieId("1").medicament(m)
                .mois(YearMonth.now().minusMonths(1)).quantiteAttribuee(30).build());

        retirer(m.getId(), "ADMIN", MOTIF)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.retire").value(true))
                .andExpect(jsonPath("$.motifRetrait").value("Rappel de lot n° 2412"))
                .andExpect(jsonPath("$.dateRetrait").exists());

        assertEquals(StatutAttribution.SUSPENDUE, attributions.findById(ceMois.getId()).orElseThrow().getStatut());
        assertEquals(StatutAttribution.ACTIVE, attributions.findById(moisPasse.getId()).orElseThrow().getStatut(), "l'historique ne change pas");

        ArgumentCaptor<Object> evenement = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq("medivault.events"), eq("medicament.retire"), evenement.capture());
        MedicamentRetire e = (MedicamentRetire) evenement.getValue();
        assertEquals(m.getId(), e.medicamentId());
        assertEquals("Morphine 10 mg", e.medicamentNom());
        assertEquals("Rappel de lot n° 2412", e.motif());
        assertNotNull(e.date());
    }

    @Test
    void medicamentRetire_plusDeVenteNiDeQuota() throws Exception {
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        quota("1", m, 50);
        retirer(m.getId(), "ADMIN", MOTIF).andExpect(status().isOk());

        mvc.perform(post("/api/ventes").contentType(MediaType.APPLICATION_JSON).content(json("1", "ORD-2026-0101", m.getId(), 1)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Médicament retiré"))
                .andExpect(jsonPath("$.avertissements").value(0));
        assertEquals("MEDICAMENT_RETIRE", tentatives.findAll().get(0).getMotif().name());
        assertEquals(0, ventes.count());

        mvc.perform(post("/api/attributions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pharmacieId\":\"2\",\"medicamentId\":" + m.getId() + ",\"mois\":\"" + YearMonth.now() + "\",\"quantiteAttribuee\":10}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("retiré du marché")));

        // la pharmacie n'est pas pénalisée pour ce refus
        mvc.perform(get("/api/risques")).andExpect(jsonPath("$[?(@.pharmacieId=='1')].refus").value(org.hamcrest.Matchers.contains(0)));
    }

    @Test
    void retrait_regles() throws Exception {
        MedicamentSensible m = medicament("Rivotril 2 mg", Categorie.PSYCHOTROPE);
        retirer(m.getId(), null, MOTIF).andExpect(status().isForbidden());
        retirer(m.getId(), "PHARMACIEN", MOTIF).andExpect(status().isForbidden());
        retirer(m.getId(), "ADMIN", "{\"motif\":\"\"}").andExpect(status().isBadRequest());
        retirer(999L, "ADMIN", MOTIF).andExpect(status().isNotFound());
        retirer(m.getId(), "ADMIN", MOTIF).andExpect(status().isOk());
        retirer(m.getId(), "ADMIN", MOTIF).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("déjà retiré")));
        verify(rabbitTemplate, times(1)).convertAndSend(eq("medivault.events"), eq("medicament.retire"), org.mockito.ArgumentMatchers.any(Object.class));
        // toujours visible dans le catalogue, marqué retiré
        mvc.perform(get("/api/medicaments-sensibles/" + m.getId())).andExpect(jsonPath("$.retire").value(true));
    }
}
