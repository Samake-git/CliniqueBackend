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
}
