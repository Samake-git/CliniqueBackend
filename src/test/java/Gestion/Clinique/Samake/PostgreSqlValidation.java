package Gestion.Clinique.Samake;

import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Base PostgreSQL jetable pour les tests de validation, activés par {@code -Dkeneyaso.validation.postgres=true}.
 * URL par défaut : {@code jdbc:postgresql://127.0.0.1:55432/keneyaso_validation} (à remplacer par
 * {@code -Dkeneyaso.validation.url=...}), utilisateur {@code keneyaso}, mot de passe dans
 * {@code KENEYASO_VALIDATION_PASSWORD}. Le schéma est recréé à chaque contexte : n'utilisez jamais une base réelle.
 * Après l'ajout d'un script Flyway, recréez cette base vide : les tables sont supprimées à la fin, pas l'historique des scripts.
 */
public final class PostgreSqlValidation {
    public static final String ACTIVATION = "keneyaso.validation.postgres";

    private PostgreSqlValidation() {
    }

    public static void configurer(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getProperty("keneyaso.validation.url",
            "jdbc:postgresql://127.0.0.1:55432/keneyaso_validation"));
        properties.add("spring.datasource.username", () -> System.getProperty("keneyaso.validation.user", "keneyaso"));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("KENEYASO_VALIDATION_PASSWORD", ""));
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }
}
