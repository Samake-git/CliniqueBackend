package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.config.StructureSchemaMigration;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import static org.junit.jupiter.api.Assertions.*;

class StructureSchemaMigrationTest {
    @Test
    void legacyRowsAreAssignedToFirstStructureAndMigrationIsRepeatable() throws Exception {
        var source = new DriverManagerDataSource("jdbc:h2:mem:legacy-migration;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
        try (Connection connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE ticket (id BIGINT PRIMARY KEY)");
            statement.execute("INSERT INTO ticket (id) VALUES (7)");
        }
        var migration = new StructureSchemaMigration();
        assertTrue(migration.structureSchemaMigrationRunner(source).initializeLegacyModules());
        migration.structureSchemaMigrationRunner(source);
        try (Connection connection = source.getConnection(); var statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT tenant_id FROM ticket WHERE id = 7")) {
            assertTrue(rows.next());
            assertEquals(1L, rows.getLong(1));
        }
    }

    @Test
    void globalLotUniquenessIsDroppedSoEachStructureCanReceiveTheSameLot() throws Exception {
        var source = new DriverManagerDataSource("jdbc:h2:mem:legacy-lots;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
        try (Connection connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE lot_pharmacie (id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL, produit VARCHAR(120), "
                    + "presentation VARCHAR(120), numero_lot VARCHAR(60), CONSTRAINT uk_ancien UNIQUE (produit, presentation, numero_lot))");
            statement.execute("INSERT INTO lot_pharmacie VALUES (1, 1, 'Produit', 'Boîte', 'L1')");
        }
        new StructureSchemaMigration().structureSchemaMigrationRunner(source);
        new StructureSchemaMigration().structureSchemaMigrationRunner(source);
        try (Connection connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("INSERT INTO lot_pharmacie VALUES (2, 2, 'Produit', 'Boîte', 'L1')");
            try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM lot_pharmacie")) {
                assertTrue(rows.next());
                assertEquals(2, rows.getInt(1));
            }
        }
    }

    @Test
    void moduleListsFrozenByOldSchemasAcceptNewModules() throws Exception {
        var source = new DriverManagerDataSource("jdbc:h2:mem:legacy-modules;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
        try (Connection connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE structure_module (structure_id BIGINT NOT NULL, module VARCHAR(255) NOT NULL "
                    + "CHECK (module IN ('ACCUEIL','CONSULTATIONS','LABORATOIRE','PHARMACIE','RENDEZ_VOUS')))");
        }
        new StructureSchemaMigration().structureSchemaMigrationRunner(source);
        new StructureSchemaMigration().structureSchemaMigrationRunner(source);
        try (Connection connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("INSERT INTO structure_module VALUES (1, 'HOSPITALISATION')");
        }
    }
}
