package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.PostgreSqlValidation;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Abonnements, paiements et facturation à la consommation sur PostgreSQL. */
@EnabledIfSystemProperty(named = PostgreSqlValidation.ACTIVATION, matches = "true")
class PostgreSqlAbonnementTest extends AbonnementWorkflowTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        PostgreSqlValidation.configurer(properties);
    }
}
