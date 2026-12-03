package Gestion.Clinique.Samake.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.sql.DataSource;
import java.sql.*;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
            supprimerUniciteGlobaleDesLots(connection);
        }
        return new MigrationState(initializeLegacyModules);
    }

    /**
     * L'ancienne contrainte (produit, presentation, numero_lot) était commune à toutes les structures : deux établissements
     * ne pouvaient pas réceptionner le même lot. Elle est retirée ; Hibernate crée ensuite la contrainte par structure.
     */
    static void supprimerUniciteGlobaleDesLots(Connection connection) throws SQLException {
        Map<String, Set<String>> contraintes = new HashMap<>();
        String requete = """
                SELECT tc.constraint_name, kcu.column_name FROM information_schema.table_constraints tc
                JOIN information_schema.key_column_usage kcu ON kcu.constraint_name = tc.constraint_name
                  AND kcu.table_name = tc.table_name AND kcu.table_schema = tc.table_schema
                WHERE LOWER(tc.table_name) = 'lot_pharmacie' AND tc.constraint_type = 'UNIQUE'""";
        try (Statement statement = connection.createStatement(); ResultSet lignes = statement.executeQuery(requete)) {
            while (lignes.next()) {
                contraintes.computeIfAbsent(lignes.getString(1), nom -> new HashSet<>())
                        .add(lignes.getString(2).toLowerCase(Locale.ROOT));
            }
        }
        String produit = connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        boolean mysql = produit.contains("mysql") || produit.contains("mariadb");
        for (var contrainte : contraintes.entrySet()) {
            if (!contrainte.getValue().equals(Set.of("produit", "presentation", "numero_lot"))) continue;
            String nom = contrainte.getKey();
            if (!nom.matches("[A-Za-z0-9_]+")) continue;
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate(mysql ? "ALTER TABLE lot_pharmacie DROP INDEX " + nom
                        : "ALTER TABLE lot_pharmacie DROP CONSTRAINT " + nom);
            }
        }
    }
    public record MigrationState(boolean initializeLegacyModules) {}
}
