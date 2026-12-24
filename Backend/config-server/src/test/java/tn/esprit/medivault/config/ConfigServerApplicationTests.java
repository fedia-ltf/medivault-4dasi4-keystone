package tn.esprit.medivault.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Le serveur démarre (sans Eureka) et sert la configuration partagée + celle du service demandé. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "eureka.client.enabled=false")
class ConfigServerApplicationTests {

    @Autowired
    private TestRestTemplate http;

    @Test
    void sertLaConfigurationPartageeEtCelleDuService() {
        String reponse = http.getForObject("/analyse-service/default", String.class);

        assertThat(reponse)
                .contains("\"name\":\"analyse-service\"")
                .contains("classpath:/config/analyse-service.yml")
                .contains("classpath:/config/application.yml")
                .contains("Analyses biologiques");
    }

    @Test
    void unServiceSansFichierRecoitQuandMemeLaConfigurationPartagee() {
        String reponse = http.getForObject("/service-inconnu/default", String.class);

        assertThat(reponse)
                .contains("classpath:/config/application.yml")
                .doesNotContain("service-inconnu.yml");
    }
}
