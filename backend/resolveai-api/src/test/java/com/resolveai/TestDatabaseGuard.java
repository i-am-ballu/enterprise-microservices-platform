package com.resolveai;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.IterableConfigurationPropertySource;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.List;
import java.util.Map;

public final class TestDatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final String URL = "jdbc:mysql://127.0.0.1:3306/resolveai_test_db?connectionTimeZone=UTC";
    private static final String UTC_SQL = "SET time_zone = '+00:00'";
    private static final List<String> CREDENTIALS = List.of(
            "TEST_DB_USERNAME", "TEST_DB_PASSWORD", "TEST_FLYWAY_USERNAME", "TEST_FLYWAY_PASSWORD");

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        // Inspect merged test properties after context customization, before bean creation.
        context.addBeanFactoryPostProcessor(factory -> verify(context.getEnvironment(), System.getenv()));
    }

    static void verify(ConfigurableEnvironment environment, Map<String, String> variables) {
        if (!List.of(environment.getActiveProfiles()).contains("test")) {
            throw new IllegalStateException("Database tests require the test profile");
        }
        var missing = CREDENTIALS.stream().filter(key -> variables.getOrDefault(key, "").isBlank()).toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing test environment variables: " + String.join(", ", missing));
        }
        if (!"resolveai_test_app".equals(variables.get("TEST_DB_USERNAME"))
                || !"resolveai_test_migrator".equals(variables.get("TEST_FLYWAY_USERNAME"))) {
            throw new IllegalStateException("Unexpected test database usernames");
        }

        var required = Map.ofEntries(
                Map.entry("spring.datasource.url", URL),
                Map.entry("spring.datasource.username", variables.get("TEST_DB_USERNAME")),
                Map.entry("spring.datasource.password", variables.get("TEST_DB_PASSWORD")),
                Map.entry("spring.datasource.hikari.connection-init-sql", UTC_SQL),
                Map.entry("spring.flyway.url", URL),
                Map.entry("spring.flyway.user", variables.get("TEST_FLYWAY_USERNAME")),
                Map.entry("spring.flyway.password", variables.get("TEST_FLYWAY_PASSWORD")),
                Map.entry("spring.flyway.enabled", "true"),
                Map.entry("spring.flyway.locations", "classpath:db/migration"),
                Map.entry("spring.flyway.init-sqls", UTC_SQL),
                Map.entry("spring.flyway.clean-disabled", "true"),
                Map.entry("spring.flyway.baseline-on-migrate", "false"),
                Map.entry("spring.jpa.hibernate.ddl-auto", "validate"),
                Map.entry("spring.jpa.open-in-view", "false"),
                Map.entry("spring.jpa.properties.hibernate.jdbc.time-zone", "UTC"),
                Map.entry("spring.sql.init.mode", "never"));

        var binder = Binder.get(environment);
        // Dynamic property sources may support lookup without listing their keys.
        for (String key : List.of("spring.datasource.hikari.jdbc-url", "spring.datasource.hikari.username",
                "spring.datasource.hikari.password", "spring.datasource.hikari.data-source-class-name",
                "spring.datasource.hikari.catalog", "spring.datasource.hikari.schema",
                "spring.datasource.jndi-name", "spring.flyway.default-schema", "spring.flyway.schemas")) {
            if (environment.containsProperty(key)) {
                throw new IllegalStateException("Forbidden test database override: " + key);
            }
        }
        required.forEach((key, expected) -> {
            String actual;
            try {
                actual = binder.bind(key, String.class).orElse(null);
            } catch (RuntimeException ignored) {
                // Binding exceptions may include raw credential values.
                throw new IllegalStateException("Cannot resolve test setting: " + key);
            }
            if (!expected.equals(actual)) {
                throw new IllegalStateException("Unsafe or missing test setting: " + key);
            }
        });

        // Reject alternate routes such as Hikari jdbc-url, JNDI, schema and driver overrides.
        var allowed = required.keySet().stream().map(ConfigurationPropertyName::of).toList();
        var prefixes = List.of("spring.datasource", "spring.flyway", "spring.jpa", "spring.sql.init")
                .stream().map(ConfigurationPropertyName::of).toList();
        for (var source : ConfigurationPropertySources.get(environment)) {
            if (source instanceof IterableConfigurationPropertySource properties) {
                for (var name : properties) {
                    if (prefixes.stream().anyMatch(prefix -> prefix.isAncestorOf(name)) && !allowed.contains(name)) {
                        throw new IllegalStateException("Additional database settings are forbidden in tests");
                    }
                }
            }
        }
    }
}
