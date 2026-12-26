package tn.esprit.medivault.notification.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Configuration centralisée des canaux par défaut et par type d'événement.
 * Par défaut : WEB=true, EMAIL=true, WHATSAPP=true pour les événements métier concernés.
 */
@Component
@ConfigurationProperties(prefix = "medivault.canaux")
@Data
public class NotificationChannelProperties {

    private boolean webParDefaut = true;
    private boolean emailParDefaut = true;
    private boolean whatsappParDefaut = true;

    private Map<String, EventChannelConfig> evenements = new HashMap<>();

    @Data
    public static class EventChannelConfig {
        private Boolean web;
        private Boolean email;
        private Boolean whatsapp;
    }
}
