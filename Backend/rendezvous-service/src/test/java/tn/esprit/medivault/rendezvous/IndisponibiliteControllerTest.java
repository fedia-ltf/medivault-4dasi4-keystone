package tn.esprit.medivault.rendezvous;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import tn.esprit.medivault.rendezvous.controller.IndisponibiliteController;
import tn.esprit.medivault.rendezvous.dto.IndisponibiliteResponse;
import tn.esprit.medivault.rendezvous.enums.StatutIndisponibilite;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;
import tn.esprit.medivault.rendezvous.service.IIndisponibiliteService;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IndisponibiliteController.class)
class IndisponibiliteControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IIndisponibiliteService indisponibiliteService;

    @Test
    void medecinCreeIndisponibilite_201() throws Exception {
        LocalDateTime debut = LocalDateTime.now().plusDays(2).withHour(14).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime fin = debut.plusHours(3);

        IndisponibiliteResponse resp = IndisponibiliteResponse.builder()
                .id(10L)
                .professionnelId("medecin-karim")
                .typeProfessionnel(TypeProfessionnel.MEDECIN)
                .dateDebut(debut)
                .dateFin(fin)
                .motif("Réunion")
                .statut(StatutIndisponibilite.ACTIVE)
                .nombreCreneauxBloques(4)
                .nombreRendezVousImpactes(0)
                .rendezVousImpactes(List.of())
                .build();

        when(indisponibiliteService.creerIndisponibilite(any(), eq("medecin-karim"), eq("MEDECIN"))).thenReturn(resp);

        String body = """
                {
                  "professionnelId": "medecin-karim",
                  "typeProfessionnel": "MEDECIN",
                  "dateDebut": "%s",
                  "dateFin": "%s",
                  "motif": "Réunion"
                }
                """.formatted(debut, fin);

        mockMvc.perform(post("/api/rendezvous/indisponibilites")
                        .header("X-User-Role", "MEDECIN")
                        .header("X-User-Id", "medecin-karim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("ACTIVE"))
                .andExpect(jsonPath("$.nombreCreneauxBloques").value(4));
    }

    @Test
    void patientRefuse_403() throws Exception {
        when(indisponibiliteService.annulerIndisponibilite(eq(1L), eq("patient-ahmed"), eq("PATIENT")))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé"));

        mockMvc.perform(delete("/api/rendezvous/indisponibilites/1")
                        .header("X-User-Role", "PATIENT")
                        .header("X-User-Id", "patient-ahmed"))
                .andExpect(status().isForbidden());
    }
}
