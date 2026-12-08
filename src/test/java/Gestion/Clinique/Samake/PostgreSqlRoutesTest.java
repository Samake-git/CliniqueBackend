package Gestion.Clinique.Samake;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Démarrage complet et contrôle d'accès de toutes les routes sur PostgreSQL. */
@EnabledIfSystemProperty(named = PostgreSqlValidation.ACTIVATION, matches = "true")
class PostgreSqlRoutesTest extends RoutesModulesTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        PostgreSqlValidation.configurer(properties);
    }
}
