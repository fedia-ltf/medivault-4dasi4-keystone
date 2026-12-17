package tn.esprit.medivault.medicament;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tn.esprit.medivault.medicament.entities.Categorie;
import tn.esprit.medivault.medicament.entities.MedicamentSensible;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Rôles transmis par la Gateway (X-User-Role, X-User-Id) : qui a le droit d'écrire
class ControleRolesApiTests extends ApiTestBase {

    private static final String MEDICAMENT = """
            {"nomCommercial":"Xanax 0,5 mg","dci":"Alprazolam","categorie":"PSYCHOTROPE",
             "description":"Anxiolytique","precautions":"Pas d'alcool"}""";

    @Test
    void seulLAdministrateurAjouteUnMedicament() throws Exception {
        for (String role : new String[]{"PATIENT", "MEDECIN", "PHARMACIEN"}) {
            mvc.perform(post("/api/medicaments-sensibles").header("X-User-Role", role)
                            .contentType(MediaType.APPLICATION_JSON).content(MEDICAMENT))
                    .andExpect(status().isForbidden());
        }
        assertEquals(0, medicaments.count());
        mvc.perform(post("/api/medicaments-sensibles").header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content(MEDICAMENT))
                .andExpect(status().isCreated());
    }

    @Test
    void seulLAdministrateurModifieOuSupprimeUnQuota() throws Exception {
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        Long id = quota("pharmacie-centrale", m, 20).getId();
        mvc.perform(delete("/api/attributions/{id}", id).header("X-User-Role", "PHARMACIEN"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/attributions").header("X-User-Role", "PHARMACIEN").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"pharmacieId":"pharmacie-centrale","medicamentId":%d,"mois":"2030-01","quantiteAttribuee":500}""".formatted(m.getId())))
                .andExpect(status().isForbidden());
        assertEquals(1, attributions.count());
        // la lecture reste ouverte à tous
        mvc.perform(get("/api/attributions").header("X-User-Role", "PATIENT")).andExpect(status().isOk());
    }

    @Test
    void unPharmacienNeVendQuePourSaPharmacie() throws Exception {
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        quota("pharmacie-marsa", m, 50);
        quota("pharmacie-centrale", m, 50);

        mvc.perform(post("/api/ventes").header("X-User-Role", "PHARMACIEN").header("X-User-Id", "pharmacie-centrale")
                        .contentType(MediaType.APPLICATION_JSON).content(json("pharmacie-marsa", "ORD-2026-0101", m.getId(), 2)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/ventes").header("X-User-Role", "PATIENT").header("X-User-Id", "patient-1")
                        .contentType(MediaType.APPLICATION_JSON).content(json("pharmacie-centrale", "ORD-2026-0101", m.getId(), 2)))
                .andExpect(status().isForbidden());
        assertEquals(0, ventes.count());

        mvc.perform(post("/api/ventes").header("X-User-Role", "PHARMACIEN").header("X-User-Id", "pharmacie-centrale")
                        .contentType(MediaType.APPLICATION_JSON).content(json("pharmacie-centrale", "ORD-2026-0101", m.getId(), 2)))
                .andExpect(status().isCreated());
    }

    @Test
    void unAppelInterneSansRoleResteAccepte() throws Exception {
        // ex. soin-domicile-service appelle POST /api/ventes par Feign, sans passer par la Gateway
        MedicamentSensible m = medicament("Subutex 8 mg", Categorie.STUPEFIANT);
        quota("pharmacie-marsa", m, 50);
        mvc.perform(post("/api/ventes").contentType(MediaType.APPLICATION_JSON).content(json("pharmacie-marsa", "ORD-2026-0101", m.getId(), 1)))
                .andExpect(status().isCreated());
    }
}
