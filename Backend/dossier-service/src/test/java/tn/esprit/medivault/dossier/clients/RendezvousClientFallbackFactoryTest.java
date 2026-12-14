package tn.esprit.medivault.dossier.clients;

import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.Test;
import tn.esprit.medivault.dossier.exceptions.AccesRefuseException;
import tn.esprit.medivault.dossier.exceptions.ServiceIndisponibleException;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RendezvousClientFallbackFactoryTest {

    private final RendezvousClientFallbackFactory factory = new RendezvousClientFallbackFactory();

    @Test
    void aucunRendezVousConfirme_404_donne403() {
        Request requete = Request.create(Request.HttpMethod.GET, "/api/rendezvous/verification", Map.of(), null,
                StandardCharsets.UTF_8, null);
        FeignException notFound = new FeignException.NotFound("aucun", requete, null, Map.of());

        assertThatThrownBy(() -> factory.create(notFound).rendezVousConfirme("patient-ahmed", "medecin-karim"))
                .isInstanceOf(AccesRefuseException.class)
                .hasMessageContaining("Aucun rendez-vous confirmé");
    }

    @Test
    void rendezvousServiceInjoignable_donne503() {
        assertThatThrownBy(() -> factory.create(new ConnectException("refus")).rendezVousConfirme("patient-ahmed", "medecin-karim"))
                .isInstanceOf(ServiceIndisponibleException.class);
    }
}
