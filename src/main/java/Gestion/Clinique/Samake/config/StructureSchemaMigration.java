package Gestion.Clinique.Samake.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.sql.DataSource;
import java.sql.*;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import java.util.ArrayList;
import java.util.Arrays;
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
                // Ajoute sans remplacer : Flyway s'est aussi inscrit comme dépendance d'Hibernate.
                var definition = factory.getBeanDefinition("entityManagerFactory");
                var existants = definition.getDependsOn() == null ? new String[0] : definition.getDependsOn();
                if (Arrays.asList(existants).contains("structureSchemaMigrationRunner")) return;
                var tous = Arrays.copyOf(existants, existants.length + 1);
                tous[existants.length] = "structureSchemaMigrationRunner";
                definition.setDependsOn(tous);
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
            ouvrirListesDeModules(connection);
            ouvrirListe(connection, List.of("CEPHALIQUE", "TRANSVERSE"), Arrays.stream(Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Presentation.values()).map(Enum::name).toList());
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
    /**
     * Hibernate fige la liste des modules dans les colonnes énumérées à leur création (contrainte CHECK sur PostgreSQL et H2,
     * type ENUM sur MySQL/MariaDB) et ne la met jamais à jour. Ces listes sont retirées quand un module plus récent
     * (Hospitalisation) y manque, pour que les tables existantes acceptent les nouveaux modules.
     */
    static void ouvrirListesDeModules(Connection connection) throws SQLException {
        ouvrirListe(connection, List.of("RENDEZ_VOUS", "PHARMACIE"), Arrays.stream(ModuleStructure.values()).map(Enum::name).toList());
    }

    /**
     * Retire les listes figées (CHECK ou ENUM) des colonnes qui contiennent tous les marqueurs mais pas toutes les valeurs actuelles
     * de l'énumération Java, pour qu'une valeur ajoutée depuis soit acceptée par les tables existantes.
     */
    static void ouvrirListe(Connection connection, List<String> marqueurs, List<String> valeurs) throws SQLException {
        String produit = connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        boolean mariadb = produit.contains("mariadb");
        boolean mysql = mariadb || produit.contains("mysql");
        String schema = mysql ? connection.getCatalog() : connection.getSchema();
        List<String[]> contraintes = new ArrayList<>();
        String requete = """
                SELECT tc.table_schema, tc.table_name, tc.constraint_name, cc.check_clause FROM information_schema.table_constraints tc
                JOIN information_schema.check_constraints cc ON cc.constraint_name = tc.constraint_name
                  AND cc.constraint_schema = tc.constraint_schema
                WHERE tc.constraint_type = 'CHECK'""";
        try (Statement statement = connection.createStatement(); ResultSet lignes = statement.executeQuery(requete)) {
            while (lignes.next()) {
                String clause = lignes.getString(4);
                if (schema != null && !schema.equalsIgnoreCase(lignes.getString(1))) continue;
                if (clause == null || !marqueurs.stream().allMatch(clause::contains) || valeurs.stream().allMatch(clause::contains)) continue;
                contraintes.add(new String[]{lignes.getString(2), lignes.getString(3)});
            }
        } catch (SQLException ignoree) {
            // Base sans vue check_constraints (MySQL 5.7) : il n'y a alors pas de contrainte CHECK à retirer.
        }
        for (String[] contrainte : contraintes) {
            if (!contrainte[0].matches("[A-Za-z0-9_]+") || !contrainte[1].matches("[A-Za-z0-9_]+")) continue;
            String guillemet = mysql ? "`" : "\"";
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE " + guillemet + contrainte[0] + guillemet
                        + (mysql && !mariadb ? " DROP CHECK " : " DROP CONSTRAINT ") + guillemet + contrainte[1] + guillemet);
            }
        }
        if (!mysql) return;
        List<String[]> colonnes = new ArrayList<>();
        String enumerees = """
                SELECT table_name, column_name, is_nullable, column_type FROM information_schema.columns
                WHERE table_schema = DATABASE() AND data_type = 'enum'""";
        try (Statement statement = connection.createStatement(); ResultSet lignes = statement.executeQuery(enumerees)) {
            while (lignes.next()) {
                String type = lignes.getString(4);
                if (type == null || !marqueurs.stream().allMatch(type::contains) || valeurs.stream().allMatch(type::contains)) continue;
                colonnes.add(new String[]{lignes.getString(1), lignes.getString(2), lignes.getString(3)});
            }
        }
        for (String[] colonne : colonnes) {
            if (!colonne[0].matches("[A-Za-z0-9_]+") || !colonne[1].matches("[A-Za-z0-9_]+")) continue;
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE `" + colonne[0] + "` MODIFY COLUMN `" + colonne[1] + "` VARCHAR(40)"
                        + ("NO".equalsIgnoreCase(colonne[2]) ? " NOT NULL" : ""));
            }
        }
    }

    public record MigrationState(boolean initializeLegacyModules) {}
}
