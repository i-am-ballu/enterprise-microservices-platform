package com.resolveai.incident.repository;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/** Explicitly disposable, committed fixtures. Never use Spring's application or test datasource here. */
@Execution(ExecutionMode.SAME_THREAD)
class DisposableIncidentOrderIT {
    private static final String SCHEMA = "resolveai_v11_rehearsal";
    private static final String USER = "resolveai_v11_probe";
    private static final String URL = "jdbc:mysql://127.0.0.1:13306/" + SCHEMA
            + "?connectionTimeZone=%2B00:00&forceConnectionTimeZoneToSession=true&connectTimeout=5000&socketTimeout=20000";
    private static final String FK = "fk_delivery_incident_order";
    private static final String INSERT = """
            INSERT INTO delivery_incident (business_case_id, purchase_order_id, po_line_id, incident_type, status, priority)
            VALUES (1, ?, NULL, 'PARTIAL_DELIVERY', 'OPEN', 'UNASSESSED')
            """;

    private static String password() {
        String password = System.getenv("V11_PROBE_PASSWORD");
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("Missing V11_PROBE_PASSWORD");
        }
        return password;
    }

    private static Connection connect() throws SQLException {
        var c = DriverManager.getConnection(URL, USER, password());
        try {
            assertThat(scalar(c, """
                    SELECT COUNT(*) WHERE DATABASE() = 'resolveai_v11_rehearsal'
                      AND SUBSTRING_INDEX(CURRENT_USER(), '@', 1) = 'resolveai_v11_probe'
                      AND @@server_uuid = ? AND VERSION() LIKE '26.7.0%'
                      AND @@global.foreign_key_checks = 1 AND @@session.foreign_key_checks = 1
                      AND @@global.innodb_native_foreign_keys = 0 AND @@session.time_zone = '+00:00'
                    """, System.getenv("V11_DISPOSABLE_SERVER_UUID"))).isOne();
            return c;
        } catch (SQLException | AssertionError e) {
            c.close();
            throw e;
        }
    }

    private static long scalar(Connection c, String query, Object... args) throws SQLException {
        try (var statement = c.prepareStatement(query)) {
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            try (var rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getLong(1);
            }
        }
    }

    private static void write(Connection c, String query, Object... args) throws SQLException {
        try (var statement = c.prepareStatement(query)) {
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            assertThat(statement.executeUpdate()).isOne();
        }
    }

    private static void migrate(String target) {
        var flyway = Flyway.configure().dataSource(URL, USER, password()).defaultSchema(SCHEMA)
                .schemas(SCHEMA).createSchemas(false).cleanDisabled(true).baselineOnMigrate(false)
                .locations("classpath:db/migration").target(target).load();
        flyway.migrate();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo(target);
    }

    private static long order(Connection c) throws SQLException {
        write(c, """
                INSERT INTO purchase_order (po_number, supplier_id, created_by_user_id, status, ordered_at, is_simulated)
                VALUES (?, 1, 1, 'OPEN', '2026-01-15', 1)
                """, UUID.randomUUID().toString());
        return scalar(c, "SELECT LAST_INSERT_ID()");
    }

    @BeforeAll
    static void rehearseOnFreshDedicatedInstance() throws SQLException {
        assertThat(System.getenv("V11_DISPOSABLE_AUTHORIZED")).isEqualTo("YES");
        assertThat(System.getenv("V11_DISPOSABLE_SERVER_UUID")).isNotBlank();
        try (var c = connect()) {
            assertThat(scalar(c, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()"))
                    .as("Require a new empty disposable schema").isZero();
            scalar(c, "SELECT COUNT(*) FROM performance_schema.data_lock_waits");
            scalar(c, "SELECT COUNT(*) FROM performance_schema.threads");
            migrate("10");
            write(c, """
                    INSERT INTO app_user (user_id, username, password_hash, display_name, active)
                    VALUES (1, 'fixture', ?, 'Inactive fixture', 0)
                    """, UUID.randomUUID().toString());
            write(c, "INSERT INTO supplier (supplier_id, supplier_code, name, active, is_simulated) VALUES (1,'S','Fixture',1,1)");
            write(c, """
                    INSERT INTO business_case (business_case_id, case_number, title, created_by_user_id, status)
                    VALUES (1, 'FIXTURE', 'Historical fixture', 1, 'OPEN')
                    """);
            long historicalOrder = order(c);
            write(c, INSERT, historicalOrder);
            long incidentId = scalar(c, "SELECT LAST_INSERT_ID()");
            c.setAutoCommit(false);
            try {
                // Reproduce on V10 only. Never retain the invalid probe across the ALTER.
                write(c, INSERT, 1_000_000_000L);
                assertThat(orphans(c)).isOne();
            } finally {
                c.rollback();
                c.setAutoCommit(true);
            }
            assertThat(orphans(c)).isZero();
            migrate("11");
            assertThat(scalar(c, """
                    SELECT COUNT(*) FROM delivery_incident WHERE delivery_incident_id = ?
                    AND purchase_order_id = ? AND business_case_id = 1 AND po_line_id IS NULL AND status = 'OPEN'
                    """, incidentId, historicalOrder)).isOne();
        }
    }

    private static long orphans(Connection c) throws SQLException {
        return scalar(c, """
                SELECT COUNT(*) FROM delivery_incident i
                LEFT JOIN purchase_order p ON p.purchase_order_id = i.purchase_order_id
                LEFT JOIN business_case b ON b.business_case_id = i.business_case_id
                LEFT JOIN purchase_order_line l ON l.po_line_id = i.po_line_id AND l.purchase_order_id = i.purchase_order_id
                WHERE p.purchase_order_id IS NULL OR b.business_case_id IS NULL
                   OR (i.po_line_id IS NOT NULL AND l.po_line_id IS NULL)
                   OR i.purchase_order_id = 0 OR i.business_case_id = 0 OR i.po_line_id = 0
                """);
    }

    private static String parentChange(boolean delete) {
        return delete ? "DELETE FROM purchase_order WHERE purchase_order_id = ?"
                : "UPDATE purchase_order SET purchase_order_id = purchase_order_id + 100000 WHERE purchase_order_id = ?";
    }

    private static void expectForeignKey(SQLException error, int code) {
        assertThat((Throwable) error).isNotNull();
        assertThat(error.getSQLState()).isEqualTo("23000");
        assertThat(error.getErrorCode()).isEqualTo(code);
        assertThat(error.getMessage()).containsPattern("\\b" + FK + "\\b");
    }

    private static SQLException attempt(Connection c, String sql, long id) {
        try {
            write(c, sql, id);
            return null;
        } catch (SQLException error) {
            return error;
        }
    }

    @Test
    void rejectsBothMissingParentsAfterAlter() throws SQLException {
        try (var c = connect()) {
            c.setAutoCommit(false);
            try {
                for (long id : new long[]{1_000_000_000L, Long.MAX_VALUE}) {
                    assertThat(scalar(c, "SELECT COUNT(*) FROM purchase_order WHERE purchase_order_id = ?", id)).isZero();
                    expectForeignKey(attempt(c, INSERT, id), 1452);
                }
            } finally {
                c.rollback();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void protectsParentWithNoOtherDependents(boolean delete) throws SQLException {
        try (var c = connect()) {
            long id = order(c);
            write(c, INSERT, id);
            c.setAutoCommit(false);
            try {
                expectForeignKey(attempt(c, parentChange(delete), id), 1451);
            } finally {
                c.rollback();
            }
            assertThat(orphans(c)).isZero();
        }
    }

    private static void awaitBlocked(Connection observer, long blocking, long waiting) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < deadline) {
            if (scalar(observer, """
                    SELECT COUNT(*) FROM performance_schema.data_lock_waits w
                    JOIN performance_schema.threads a ON a.thread_id = w.blocking_thread_id
                    JOIN performance_schema.threads b ON b.thread_id = w.requesting_thread_id
                    WHERE a.processlist_id = ? AND b.processlist_id = ?
                    """, blocking, waiting) > 0) {
                return;
            }
            Thread.sleep(25);
        }
        fail("No verified lock wait between rehearsal connections");
    }

    @ParameterizedTest
    @CsvSource({"true,true,true", "true,true,false", "true,false,true", "true,false,false",
            "false,true,true", "false,true,false", "false,false,true", "false,false,false"})
    void serializesParentAndChild(boolean childFirst, boolean delete, boolean commitFirst) throws Exception {
        try (var observer = connect(); var first = connect(); var second = connect();
             var worker = Executors.newSingleThreadExecutor()) {
            long id = order(observer);
            long blocking = scalar(first, "SELECT CONNECTION_ID()");
            long waiting = scalar(second, "SELECT CONNECTION_ID()");
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            try {
                write(first, childFirst ? INSERT : parentChange(delete), id);
                var result = worker.submit(() -> attempt(second, childFirst ? parentChange(delete) : INSERT, id));
                awaitBlocked(observer, blocking, waiting);
                if (commitFirst) {
                    first.commit();
                    expectForeignKey(result.get(10, TimeUnit.SECONDS), childFirst ? 1451 : 1452);
                    second.rollback();
                } else {
                    first.rollback();
                    assertThat((Throwable) result.get(10, TimeUnit.SECONDS)).isNull();
                    second.commit();
                }
            } finally {
                first.rollback();
                second.rollback();
            }
            long expected = childFirst == commitFirst ? 1 : 0;
            assertThat(scalar(observer, "SELECT COUNT(*) FROM purchase_order WHERE purchase_order_id = ?", id))
                    .isEqualTo(expected);
            assertThat(scalar(observer, "SELECT COUNT(*) FROM delivery_incident WHERE purchase_order_id = ?", id))
                    .isEqualTo(expected);
            assertThat(orphans(observer)).isZero();
        }
    }
}
