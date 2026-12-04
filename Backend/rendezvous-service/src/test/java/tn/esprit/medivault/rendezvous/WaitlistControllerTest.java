package tn.esprit.medivault.rendezvous;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tn.esprit.medivault.rendezvous.controller.WaitlistController;
import tn.esprit.medivault.rendezvous.dto.DemandeAttenteResponse;
import tn.esprit.medivault.rendezvous.enums.StatutDemandeAttente;
import tn.esprit.medivault.rendezvous.enums.TypeProfessionnel;
import tn.esprit.medivault.rendezvous.messaging.WaitlistNotificationStreamService;
import tn.esprit.medivault.rendezvous.service.IWaitlistService;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(WaitlistController.class)
class WaitlistControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IWaitlistService waitlistService;

    @MockitoBean
    private WaitlistNotificationStreamService notificationStreamService;

    @Test
    void patientNePeutPasCreerPourUnAutrePatient_403() throws Exception {
        String body = """
                {
                  "patientId": "patient-autre",
                  "professionnelId": "medecin-sami",
                  "typeProfessionnel": "MEDECIN",
                  "dateDebutSouhaitee": "%s",
                  "dateFinSouhaitee": "%s",
                  "joursPreferes": ["WEDNESDAY"],
                  "heureDebut": "14:00:00",
                  "heureFin": "18:00:00",
                  "motif": "Suivi"
                }
                """.formatted(LocalDate.now(), LocalDate.now().plusDays(7));

        mockMvc.perform(post("/api/rendezvous/waitlist")
                        .header("X-User-Role", "PATIENT")
                        .header("X-User-Id", "patient-ahmed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void patientRejointWaitlist_201() throws Exception {
        DemandeAttenteResponse resp = DemandeAttenteResponse.builder()
                .id(1L)
                .patientId("patient-ahmed")
                .professionnelId("medecin-sami")
                .typeProfessionnel(TypeProfessionnel.MEDECIN)
                .dateDebutSouhaitee(LocalDate.now())
                .dateFinSouhaitee(LocalDate.now().plusDays(15))
                .joursPreferes(Set.of(DayOfWeek.WEDNESDAY))
                .heureDebut(LocalTime.of(14, 0))
                .heureFin(LocalTime.of(18, 0))
                .motif("Suivi")
                .statut(StatutDemandeAttente.EN_ATTENTE)
                .propositions(List.of())
                .build();

        when(waitlistService.rejoindreWaitlist(any())).thenReturn(resp);

        String body = """
                {
                  "patientId": "patient-ahmed",
                  "professionnelId": "medecin-sami",
                  "typeProfessionnel": "MEDECIN",
                  "dateDebutSouhaitee": "%s",
                  "dateFinSouhaitee": "%s",
                  "joursPreferes": ["WEDNESDAY"],
                  "heureDebut": "14:00:00",
                  "heureFin": "18:00:00",
                  "motif": "Suivi"
                }
                """.formatted(LocalDate.now(), LocalDate.now().plusDays(15));

        mockMvc.perform(post("/api/rendezvous/waitlist")
                        .header("X-User-Role", "PATIENT")
                        .header("X-User-Id", "patient-ahmed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"));
    }

    @Test
    void patientNePeutPasConsulterDemandesProfessionnel_403() throws Exception {
        mockMvc.perform(get("/api/rendezvous/waitlist/professionnel/medecin-sami")
                        .header("X-User-Role", "PATIENT")
                        .header("X-User-Id", "patient-ahmed"))
                .andExpect(status().isForbidden());
    }
}
