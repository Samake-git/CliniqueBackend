package Gestion.Clinique.Samake;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Inscription des structures, console plateforme et tarifs sur PostgreSQL. */
@EnabledIfSystemProperty(named = PostgreSqlValidation.ACTIVATION, matches = "true")
class PostgreSqlPlatformTest extends PlatformWorkflowTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        PostgreSqlValidation.configurer(properties);
    }
}
