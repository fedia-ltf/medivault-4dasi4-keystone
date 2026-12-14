package tn.esprit.medivault.notification.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI notificationOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("MediVault - notification-service")
                .description("Module commun centralisé de gestion, persistance et diffusion (SSE / e-mail) des notifications")
                .version("1.0"));
    }
}
