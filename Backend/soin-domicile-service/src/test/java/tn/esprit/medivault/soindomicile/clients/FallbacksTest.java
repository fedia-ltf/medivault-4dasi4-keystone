package tn.esprit.medivault.soindomicile.clients;

import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.medivault.soindomicile.dto.VenteRequest;
import tn.esprit.medivault.soindomicile.exceptions.OrdonnanceInvalideException;
import tn.esprit.medivault.soindomicile.exceptions.RegleMetierException;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Réponses de repli (Resilience4j) quand ordonnance-service ou medicament-service répond mal ou tombe. */
class FallbacksTest {

    private static final Request REQUETE =
            Request.create(Request.HttpMethod.GET, "/x", Map.of(), null, StandardCharsets.UTF_8, null);
    private static final VenteRequest VENTE = new VenteRequest("ph-ennasr", "ORD-2026-0001", 7L, 1);

    @Test
    void ordonnanceIntrouvable_422() {
        FeignException notFound = new FeignException.NotFound("404", REQUETE, null, Map.of());

        assertThatThrownBy(() -> new OrdonnanceClientFallback().create(notFound).getById(99L))
                .isInstanceOf(OrdonnanceInvalideException.class)
                .hasMessageContaining("99");
    }

    @Test
    void ordonnanceServiceEnPanne_503() {
        assertThatThrownBy(() -> new OrdonnanceClientFallback().create(new ConnectException("refus")).getById(1L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
    }

    @Test
    void quotaDeMedicamentAtteint_409() {
        FeignException conflit = new FeignException.Conflict("409", REQUETE, null, Map.of());

        assertThatThrownBy(() -> new MedicamentClientFallback().create(conflit).enregistrerVente(VENTE))
                .isInstanceOf(RegleMetierException.class);
    }

    @Test
    void venteRefuseeParMedicamentService_403_raisonTransmise() {
        byte[] corps = "{\"title\":\"Aucun quota\",\"detail\":\"Aucun quota n'est attribué à cette pharmacie pour ce médicament ce mois-ci.\"}"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        FeignException refus = new FeignException.Forbidden("403", REQUETE, corps, Map.of());

        assertThatThrownBy(() -> new MedicamentClientFallback().create(refus).enregistrerVente(VENTE))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("Aucun quota");
    }

    @Test
    void medicamentServiceEnPanne_503() {
        assertThatThrownBy(() -> new MedicamentClientFallback().create(new ConnectException("refus")).enregistrerVente(VENTE))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
    }
}
