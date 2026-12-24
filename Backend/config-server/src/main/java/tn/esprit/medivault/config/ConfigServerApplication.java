package tn.esprit.medivault.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.config.server.EnableConfigServer;

/**
 * config-server : configuration centralisée de MediVault (Spring Cloud Config, port 8888).
 * Profil « native » : les fichiers sont lus dans src/main/resources/config, sans dépôt Git séparé.
 *   config/application.yml      -> partagé par tous les microservices
 *   config/<spring.application.name>.yml -> propre à un microservice (ex. analyse-service.yml)
 * Chaque microservice l'importe avec spring.config.import=optional:configserver:... :
 * s'il est arrêté, le service démarre quand même avec sa configuration locale.
 */
@SpringBootApplication
@EnableConfigServer
public class ConfigServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ConfigServerApplication.class, args);
    }
}
