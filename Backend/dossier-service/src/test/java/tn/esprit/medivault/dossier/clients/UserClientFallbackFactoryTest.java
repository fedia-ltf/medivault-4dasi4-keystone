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

class UserClientFallbackFactoryTest {

    private final UserClientFallbackFactory factory = new UserClientFallbackFactory();

    @Test
    void compteIntrouvable_404_donne403() {
        Request requete = Request.create(Request.HttpMethod.GET, "/api/utilisateurs/inconnu", Map.of(), null,
                StandardCharsets.UTF_8, null);
        FeignException notFound = new FeignException.NotFound("introuvable", requete, null, Map.of());

        assertThatThrownBy(() -> factory.create(notFound).trouverUtilisateur("inconnu"))
                .isInstanceOf(AccesRefuseException.class);
    }

    @Test
    void userServiceInjoignable_donne503() {
        assertThatThrownBy(() -> factory.create(new ConnectException("refus")).trouverUtilisateur("medecin-karim"))
                .isInstanceOf(ServiceIndisponibleException.class);
    }
}
