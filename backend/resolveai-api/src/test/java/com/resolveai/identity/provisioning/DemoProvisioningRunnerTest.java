package com.resolveai.identity.provisioning;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DemoProvisioningRunnerTest {
    private static final String URL = "jdbc:mysql://127.0.0.1:3306/resolveai_db?connectionTimeZone=UTC";
    private static final String ACCOUNT = "resolveai_app";
    private static final String ENABLE = "resolveai.demo.provisioning.enabled=true";
    private static final String PROFILE = "spring.profiles.active=demo-provision";

    @Test
    void disabledByDefaultAndWithOnlyOneOptIn() {
        var runner = new ApplicationContextRunner().withUserConfiguration(DemoProvisioningRunner.class);
        for (String options : new String[]{"spring.profiles.active=default", PROFILE, ENABLE}) {
            runner.withPropertyValues(options).run(context -> assertThat(context)
                    .hasNotFailed().doesNotHaveBean(DemoProvisioningRunner.class)
                    .doesNotHaveBean(DemoUserProvisioningService.class));
        }
    }

    @Test
    void webApplicationCannotActivateCommand() {
        new WebApplicationContextRunner().withUserConfiguration(DemoProvisioningRunner.class)
                .withPropertyValues(PROFILE, ENABLE).run(context -> assertThat(context)
                        .hasNotFailed().doesNotHaveBean(DemoProvisioningRunner.class));
    }

    @Test
    void bothOptInsActivatePreflightBeforeCreatingDatabaseBeans() {
        new ApplicationContextRunner().withUserConfiguration(DemoProvisioningRunner.class)
                .withPropertyValues(PROFILE, ENABLE, "spring.flyway.enabled=true", "spring.datasource.url=" + URL)
                .run(context -> assertThat(context.getStartupFailure()).hasMessage("Demo provisioning failed: UNSAFE_CONFIGURATION"));
    }

    private MockEnvironment development() throws IOException {
        var env = new MockEnvironment();
        env.setActiveProfiles("demo-provision");
        env.getPropertySources().addLast(new ResourcePropertySource("classpath:application-demo-provision.properties"));
        env.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
        return env.withProperty("DB_URL", URL).withProperty("DB_USERNAME", ACCOUNT);
    }

    @Test
    void requiresAnIndependentRuntimeAccountAndSoleProfile() throws IOException {
        var env = development();
        DemoDatabaseGuard.checkConfiguration(env, ACCOUNT);
        for (String invalid : new String[]{null, "root", "resolveai_test_app", "resolveai_migrator", "resolveai_other"}) {
            assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConfiguration(env, invalid));
        }
        env.setActiveProfiles("demo-provision", "test");
        assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConfiguration(env, ACCOUNT));
    }

    @ParameterizedTest
    @CsvSource({
            "resolveai_other,resolveai_other",
            "resolveai_app,resolveai_other",
            "resolveai_other,resolveai_app",
            "resolveai_migrator,resolveai_migrator",
            "resolveai_test_app,resolveai_test_app",
            "resolveai_test_migrator,resolveai_test_migrator",
            "root,root",
            "RESOLVEAI_APP,RESOLVEAI_APP"
    })
    void rejectsUnapprovedOrMismatchedAccounts(String datasource, String expected) throws IOException {
        var env = development().withProperty("spring.datasource.username", datasource);
        assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConfiguration(env, expected))
                .withMessage("Demo provisioning failed: INVALID_RUNTIME_ACCOUNT");
    }

    @ParameterizedTest
    @CsvSource({
            "spring.datasource.url,jdbc:mysql://127.0.0.1:3306/resolveai_test_db?connectionTimeZone=UTC",
            "spring.datasource.url,jdbc:mysql://remote:3306/resolveai_db?connectionTimeZone=UTC",
            "spring.datasource.hikari.jdbc-url,jdbc:mysql://remote/db",
            "spring.datasource.hikari.data-source-properties.databaseName,other",
            "spring.datasource.username,root",
            "spring.jpa.properties.hibernate.default_catalog,other",
            "spring.flyway.enabled,true"
    })
    void rejectsUnsafeOverrides(String key, String value) throws IOException {
        var env = development().withProperty(key, value);
        assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConfiguration(env, ACCOUNT));
    }

    @Test
    void checksLiveUrlDatabaseAndBothAccountIdentities() throws Exception {
        var connection = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        var statement = mock(Statement.class);
        var row = mock(ResultSet.class);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getURL()).thenReturn(URL);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(row);
        when(row.next()).thenReturn(true);
        when(row.getString(1)).thenReturn("resolveai_db");
        when(row.getString(2)).thenReturn(ACCOUNT + "@127.0.0.1");
        when(row.getString(3)).thenReturn(ACCOUNT + "@127.0.0.1");
        when(row.getInt(4)).thenReturn(3306);
        DemoDatabaseGuard.checkConnection(connection, ACCOUNT);
        assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConnection(connection, "resolveai_other"));
        for (String account : new String[]{"resolveai_app@localhost", "resolveai_app@%", "resolveai_app@127.0.0.10",
                "resolveai_other@127.0.0.1", "resolveai_migrator@127.0.0.1"}) {
            when(row.getString(2)).thenReturn(account);
            assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConnection(connection, ACCOUNT));
        }
        when(row.getString(2)).thenReturn(ACCOUNT + "@127.0.0.1");
        String[] codes = {"DATABASE_IDENTITY_MISMATCH", "AUTHENTICATED_ACCOUNT_MISMATCH", "LOGIN_USERNAME_MISMATCH"};
        for (int i = 1; i <= 3; i++) {
            String original = row.getString(i);
            when(row.getString(i)).thenReturn("other");
            assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConnection(connection, ACCOUNT))
                    .withMessage("Demo provisioning failed: " + codes[i - 1]);
            when(row.getString(i)).thenReturn(original);
        }
        when(row.getInt(4)).thenReturn(3307);
        assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConnection(connection, ACCOUNT))
                .withMessage("Demo provisioning failed: DATABASE_PORT_MISMATCH");
        when(metadata.getURL()).thenReturn("jdbc:mysql://remote/resolveai_db");
        assertThatIllegalStateException().isThrownBy(() -> DemoDatabaseGuard.checkConnection(connection, ACCOUNT))
                .withMessage("Demo provisioning failed: JDBC_URL_MISMATCH");
    }
}
