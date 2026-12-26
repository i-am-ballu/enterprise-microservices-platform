package com.resolveai.identity.provisioning;

import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.IterableConfigurationPropertySource;
import org.springframework.core.env.ConfigurableEnvironment;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static com.resolveai.identity.provisioning.ProvisioningFailure.*;

final class DemoDatabaseGuard {
    private static final String URL = "jdbc:mysql://127.0.0.1:3306/resolveai_db?connectionTimeZone=UTC";
    private static final String RUNTIME_USER = "resolveai_app";
    private static final String AUTHENTICATED_ACCOUNT = RUNTIME_USER + "@127.0.0.1";

    private DemoDatabaseGuard() {}

    static void checkConfiguration(ConfigurableEnvironment env, String expected) {
        try {
            validateConfiguration(env, expected);
        } catch (RuntimeException error) {
            throw sanitize(error, UNSAFE_CONFIGURATION);
        }
    }

    private static void validateConfiguration(ConfigurableEnvironment env, String expected) {
        if (!List.of(env.getActiveProfiles()).equals(List.of("demo-provision"))) {
            throw PROFILE_MISMATCH.failure();
        }
        if (!URL.equals(env.getProperty("spring.datasource.url"))) {
            throw DATASOURCE_URL_MISMATCH.failure();
        }
        if (!"false".equals(env.getProperty("spring.flyway.enabled"))
                || !"validate".equals(env.getProperty("spring.jpa.hibernate.ddl-auto"))
                || !"never".equals(env.getProperty("spring.sql.init.mode"))
                || !"SET time_zone = '+00:00'".equals(env.getProperty("spring.datasource.hikari.connection-init-sql"))
                || env.containsProperty("spring.datasource.hikari.jdbc-url")
                || env.containsProperty("spring.datasource.hikari.username")
                || env.containsProperty("spring.datasource.jndi-name")
                || env.containsProperty("spring.jpa.properties.hibernate.default_catalog")
                || env.containsProperty("spring.jpa.properties.hibernate.default_schema")) {
            throw UNSAFE_CONFIGURATION.failure();
        }
        if (!RUNTIME_USER.equals(expected)
                || !RUNTIME_USER.equals(env.getProperty("spring.datasource.username"))
                || RUNTIME_USER.equals(env.getProperty("FLYWAY_USERNAME"))) {
            throw INVALID_RUNTIME_ACCOUNT.failure();
        }
        // Reject alternate driver, pool and Hibernate connection settings, including relaxed names.
        var roots = List.of(ConfigurationPropertyName.of("spring.datasource"), ConfigurationPropertyName.of("spring.jpa"));
        var allowed = List.of("spring.datasource.url", "spring.datasource.username", "spring.datasource.password",
                "spring.datasource.hikari.connection-init-sql", "spring.jpa.hibernate.ddl-auto", "spring.jpa.show-sql",
                "spring.jpa.open-in-view", "spring.jpa.properties.hibernate.jdbc.time-zone")
                .stream().map(ConfigurationPropertyName::of).toList();
        for (var source : ConfigurationPropertySources.get(env)) {
            if (source instanceof IterableConfigurationPropertySource properties) {
                for (var name : properties) {
                    if (roots.stream().anyMatch(root -> root.isAncestorOf(name)) && !allowed.contains(name)) {
                        throw UNSAFE_CONFIGURATION.failure();
                    }
                }
            }
        }
    }

    static void checkConnection(Connection connection, String expected) {
        try {
            if (!URL.equals(connection.getMetaData().getURL())) {
                throw JDBC_URL_MISMATCH.failure();
            }
            if (!RUNTIME_USER.equals(expected)) {
                throw INVALID_RUNTIME_ACCOUNT.failure();
            }
            try (var statement = connection.createStatement();
                 var row = statement.executeQuery("SELECT DATABASE(), CURRENT_USER(), USER(), @@port")) {
                if (!row.next() || !"resolveai_db".equals(row.getString(1))) {
                    throw DATABASE_IDENTITY_MISMATCH.failure();
                }
                if (!AUTHENTICATED_ACCOUNT.equals(row.getString(2))) {
                    throw AUTHENTICATED_ACCOUNT_MISMATCH.failure();
                }
                String login = row.getString(3);
                if (login == null || !login.startsWith(RUNTIME_USER + "@")) {
                    throw LOGIN_USERNAME_MISMATCH.failure();
                }
                if (row.getInt(4) != 3306) {
                    throw DATABASE_PORT_MISMATCH.failure();
                }
            }
        } catch (SQLException | RuntimeException error) {
            throw sanitize(error, DATABASE_IDENTITY_CHECK_FAILED);
        }
    }
}
