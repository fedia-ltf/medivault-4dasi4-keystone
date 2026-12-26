package tn.esprit.medivault.notification.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

/**
 * Migration légère et idempotente pour les bases H2 existantes (volume Docker notification-data).
 * Ajoute les colonnes multi-canal sur NOTIFICATIONS si elles manquent (ex. après mise à jour depuis une ancienne image).
 */
@Component
@Slf4j
public class NotificationSchemaUpdater {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public NotificationSchemaUpdater(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    @jakarta.annotation.PostConstruct
    public void appliquerMigrations() {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product == null || !product.toLowerCase().contains("h2")) {
                return;
            }
            if (!tableExiste("NOTIFICATIONS")) {
                return;
            }
            ajouterColonneSiAbsente("STATUT_WEB", "VARCHAR(20) DEFAULT 'SENT' NOT NULL");
            ajouterColonneSiAbsente("STATUT_EMAIL_CANAL", "VARCHAR(20) DEFAULT 'NON_APPLICABLE' NOT NULL");
            ajouterColonneSiAbsente("STATUT_WHATSAPP", "VARCHAR(20) DEFAULT 'NON_APPLICABLE' NOT NULL");
        } catch (Exception ex) {
            log.warn("Impossible de vérifier/appliquer la migration H2 sur NOTIFICATIONS : {}", ex.getMessage());
        }
    }

    private boolean tableExiste(String table) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE UPPER(TABLE_NAME) = UPPER(?)",
                Integer.class, table);
        return count != null && count > 0;
    }

    private void ajouterColonneSiAbsente(String colonne, String definition) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE UPPER(TABLE_NAME) = 'NOTIFICATIONS' AND UPPER(COLUMN_NAME) = UPPER(?)",
                Integer.class, colonne);
        if (count == null || count == 0) {
            jdbcTemplate.execute("ALTER TABLE NOTIFICATIONS ADD COLUMN " + colonne + " " + definition);
            log.info("Migration H2 appliquée : colonne NOTIFICATIONS.{} ajoutée", colonne);
        }
    }
}
