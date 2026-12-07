package Gestion.Clinique.Samake;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Verifies real platform login, provisioning, tariffs and module revocation on MariaDB. */
@EnabledIfSystemProperty(named = "keneyaso.validation.sql", matches = "true")
class MariaDbPlatformValidationTest extends PlatformWorkflowTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getProperty("keneyaso.validation.url",
            "jdbc:mysql://127.0.0.1:13317/keneyaso_validation"));
        properties.add("spring.datasource.username", () -> "root");
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("KENEYASO_VALIDATION_PASSWORD", ""));
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }
}
