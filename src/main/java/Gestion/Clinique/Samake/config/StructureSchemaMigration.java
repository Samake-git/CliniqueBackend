package Gestion.Clinique.Samake.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.sql.DataSource;
import java.sql.*;
import java.util.List;

@Configuration
public class StructureSchemaMigration {
    private static final List<String> TABLES = List.of("utilisateur", "analyse", "categorie_analyse", "consultation",
        "delivrance", "departement", "emploi_du_temps", "facture", "file_info", "lot_pharmacie", "paiement",
        "motif_consultation", "prescription", "prescription_detail", "rapport_laboratoire", "reglement_facture",
        "rendez_vous", "resultat_examen", "suivi_critique", "ticket", "triage", "type_analyse");

    @Bean
    static BeanFactoryPostProcessor migrationBeforeHibernate() {
        return factory -> {
            if (factory.containsBeanDefinition("entityManagerFactory")) {
                factory.getBeanDefinition("entityManagerFactory").setDependsOn("structureSchemaMigrationRunner");
            }
        };
    }

    @Bean
    public MigrationState structureSchemaMigrationRunner(DataSource source) throws SQLException {
        boolean initializeLegacyModules;
        try (Connection connection = source.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            try (ResultSet tables = metadata.getTables(connection.getCatalog(), null, "structure_module", new String[]{"TABLE"})) {
                initializeLegacyModules = !tables.next();
            }
            for (String table : TABLES) {
                boolean exists;
                try (ResultSet tables = metadata.getTables(connection.getCatalog(), null, table, new String[]{"TABLE"})) {
                    exists = tables.next();
                }
                if (!exists) continue;
                boolean migrated;
                try (ResultSet columns = metadata.getColumns(connection.getCatalog(), null, table, "tenant_id")) {
                    migrated = columns.next();
                }
                if (!migrated) {
                    try (Statement statement = connection.createStatement()) {
                        statement.executeUpdate("ALTER TABLE " + table + " ADD COLUMN tenant_id BIGINT NOT NULL DEFAULT 1");
                        statement.executeUpdate("CREATE INDEX ix_" + table + "_tenant ON " + table + " (tenant_id)");
                    }
                }
            }
        }
        return new MigrationState(initializeLegacyModules);
    }
    public record MigrationState(boolean initializeLegacyModules) {}
}
