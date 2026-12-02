package Gestion.Clinique.Samake;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Parcours de soins complet sur PostgreSQL. */
@EnabledIfSystemProperty(named = PostgreSqlValidation.ACTIVATION, matches = "true")
class PostgreSqlValidationTest extends SamakeApplicationTests {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        PostgreSqlValidation.configurer(properties);
    }
}
