package com.resolveai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TestDatabaseGuardTest {

    private final MockEnvironment environment = new MockEnvironment();
    private final Map<String, String> variables = Map.of(
            "TEST_DB_USERNAME", "resolveai_test_app",
            "TEST_DB_PASSWORD", UUID.randomUUID().toString(),
            "TEST_FLYWAY_USERNAME", "resolveai_test_migrator",
            "TEST_FLYWAY_PASSWORD", UUID.randomUUID().toString());

    @BeforeEach
    void loadPropertiesWithoutStartingSpringBoot() throws IOException {
        environment.setActiveProfiles("test");
        variables.forEach(environment::setProperty);
        environment.getPropertySources().addLast(new ResourcePropertySource("classpath:application-test.properties"));
        environment.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
    }

    @Test
    void acceptsDedicatedProfileWithDevelopmentSettingsPresent() {
        environment.setProperty("DB_URL", "jdbc:mysql://127.0.0.1:3306/resolveai_db");
        TestDatabaseGuard.verify(environment, variables);
    }

    @Test
    void rejectsHiddenPoolOverride() {
        environment.getPropertySources().addFirst(new PropertySource<>("dynamic") {
            @Override
            public Object getProperty(String name) {
                return name.equals("spring.datasource.hikari.jdbc-url") ? "jdbc:mysql://localhost/resolveai_db" : null;
            }
        });
        assertRejected();
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc:mysql://localhost:3306/resolveai_test_db?connectionTimeZone=UTC",
            "jdbc:mysql://127.0.0.1:3307/resolveai_test_db?connectionTimeZone=UTC",
            "jdbc:mysql://127.0.0.1:3306/resolveai_test_db?connectionTimeZone=UTC&user=unexpected"})
    void rejectsAlternateEndpointsAndParameters(String url) {
        environment.setProperty("spring.flyway.url", url);
        assertRejected();
    }

    @Test
    void requiresTestProfile() {
        environment.setActiveProfiles("dev");
        assertRejected();
    }

    @Test
    void reportsMissingVariablesEvenWhenSpringPropertiesAreAvailable() {
        var error = assertThrows(IllegalStateException.class, () -> TestDatabaseGuard.verify(environment, Map.of()));
        variables.keySet().forEach(key -> assertTrue(error.getMessage().contains(key)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"spring.datasource.url", "spring.flyway.url", "spring.datasource.hikari.jdbc-url"})
    void rejectsDevelopmentUrls(String key) {
        environment.setProperty(key, "jdbc:mysql://127.0.0.1:3306/resolveai_db?connectionTimeZone=UTC");
        assertRejected();
    }

    @ParameterizedTest
    @ValueSource(strings = {"spring.datasource.username", "spring.flyway.user", "spring.datasource.hikari.username"})
    void rejectsUnexpectedUsers(String key) {
        environment.setProperty(key, "unexpected");
        assertRejected();
    }

    @ParameterizedTest
    @ValueSource(strings = {"spring.datasource.password", "spring.flyway.password"})
    void rejectsCredentialOverridesWithoutDisclosingValues(String key) {
        String override = UUID.randomUUID().toString();
        environment.setProperty(key, override);
        assertFalse(assertRejected().getMessage().contains(override));
    }

    @ParameterizedTest
    @ValueSource(strings = {"spring.datasource.hikari.data-source-properties.databaseName",
            "spring.flyway.schemas[0]", "spring.jpa.properties.hibernate.default_catalog"})
    void rejectsAlternateSchemaSettings(String key) {
        environment.setProperty(key, "resolveai_db");
        assertRejected();
    }

    private IllegalStateException assertRejected() {
        var error = assertThrows(IllegalStateException.class, () -> TestDatabaseGuard.verify(environment, variables));
        variables.values().forEach(value -> assertFalse(error.getMessage().contains(value)));
        return error;
    }
}
