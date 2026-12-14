package tn.esprit.medivault.medicament.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

// Petite migration au démarrage. La base H2 est gardée dans un volume Docker et Hibernate (ddl-auto=update)
// ajoute les nouvelles tables, mais ne modifie pas une colonne existante : la colonne « motif » des refus
// n'accepte alors que les anciennes valeurs (contrôle ou type ENUM). On la passe en texte libre pour accepter
// les nouveaux motifs (ex. ALLERGIE_PATIENT). Sans effet si c'est déjà fait.
@Component
@Order(0)
@RequiredArgsConstructor
@Slf4j
public class MigrationSchema implements ApplicationRunner {

    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        try {
            List<String> controles = jdbc.queryForList("""
                    SELECT tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
                    JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc ON cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME
                    WHERE tc.TABLE_NAME = 'TENTATIVE_REFUSEE' AND tc.CONSTRAINT_TYPE = 'CHECK'
                      AND UPPER(cc.CHECK_CLAUSE) LIKE '%MOTIF%'""", String.class);
            for (String nom : controles) {
                jdbc.execute("ALTER TABLE TENTATIVE_REFUSEE DROP CONSTRAINT \"" + nom.replace("\"", "") + "\"");
                log.info("Migration : contrôle {} retiré de la colonne motif", nom);
            }
            List<String> types = jdbc.queryForList("""
                    SELECT DATA_TYPE FROM INFORMATION_SCHEMA.COLUMNS
                    WHERE TABLE_NAME = 'TENTATIVE_REFUSEE' AND COLUMN_NAME = 'MOTIF'""", String.class);
            if (!types.isEmpty() && types.get(0).toUpperCase().contains("ENUM")) {
                jdbc.execute("ALTER TABLE TENTATIVE_REFUSEE ALTER COLUMN MOTIF SET DATA TYPE VARCHAR(40)");
                log.info("Migration : colonne motif passée en VARCHAR(40)");
            }
        } catch (Exception e) {
            log.warn("Migration du schéma ignorée : {}", e.getMessage());
        }
    }
}
