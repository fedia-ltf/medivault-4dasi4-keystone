package tn.esprit.medivault.rendezvous.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Assure la compatibilité ascendante d'une base H2 persistée avant l'ajout de Smart Availability :
 * - ajoute reprogrammation_refusee avec DEFAULT FALSE si la table rendez_vous contient déjà des lignes
 * - élargit la colonne statut en VARCHAR(40) pour accepter A_REPROGRAMMER et REPROGRAMME.
 */
@Component
@Slf4j
public class RendezVousSchemaUpdater implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof DataSource dataSource) {
            migrerSchemaH2SiNecessaire(dataSource);
        }
        return bean;
    }

    private void migrerSchemaH2SiNecessaire(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (product == null || !product.toLowerCase().contains("h2")) {
                return;
            }
            boolean tableExiste;
            try (ResultSet rs = conn.getMetaData().getTables(null, null, "RENDEZ_VOUS", null)) {
                tableExiste = rs.next();
            }
            if (!tableExiste) {
                return;
            }
            try (Statement st = conn.createStatement()) {
                st.execute("ALTER TABLE RENDEZ_VOUS ADD COLUMN IF NOT EXISTS REPROGRAMMATION_REFUSEE BOOLEAN DEFAULT FALSE NOT NULL");
                st.execute("ALTER TABLE RENDEZ_VOUS ALTER COLUMN STATUT SET DATA TYPE VARCHAR(40)");
            }
            log.info("Migration H2 appliquée sur la table RENDEZ_VOUS (reprogrammation_refusee & statut VARCHAR(40))");
        } catch (Exception e) {
            log.warn("Vérification schéma H2 ignorée : {}", e.getMessage());
        }
    }
}
