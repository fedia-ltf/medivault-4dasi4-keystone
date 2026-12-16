package tn.esprit.medivault.ordonnance.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Hibernate 6 crée la colonne ordonnance.statut en ENUM MySQL avec les valeurs connues à sa création ;
 * ddl-auto=update ne l'élargit jamais. Pour accepter les nouveaux statuts (ANNULEE), la colonne est
 * passée une fois en VARCHAR(40). Sans effet si elle l'est déjà (ou si la base n'est pas MySQL).
 */
@Component
@Slf4j
public class ColonneStatutOrdonnance {

    private final JdbcTemplate jdbc;

    public ColonneStatutOrdonnance(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void elargirSiEnum() {
        try {
            List<String> types = jdbc.queryForList(
                    "SELECT DATA_TYPE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()"
                            + " AND TABLE_NAME = 'ordonnance' AND COLUMN_NAME = 'statut'", String.class);
            if (!types.isEmpty() && "enum".equalsIgnoreCase(types.get(0))) {
                jdbc.execute("ALTER TABLE ordonnance MODIFY statut VARCHAR(40) NOT NULL");
                log.info("Colonne ordonnance.statut passée de ENUM à VARCHAR(40) (nouveau statut ANNULEE)");
            }
        } catch (Exception e) {
            log.warn("Vérification de la colonne ordonnance.statut impossible : {}", e.getMessage());
        }
    }
}
