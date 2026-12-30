package com.resolveai.procurement.review;

import com.resolveai.identity.service.CurrentRoleGuard;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionDefinition;

import java.util.concurrent.*;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.util.List;
import java.sql.ResultSet;
import static org.junit.jupiter.api.Assertions.assertAll;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;

import static com.resolveai.procurement.review.WarehouseReviewFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;


/** Explicitly opt-in. Existing K3 fixtures are retained. Each scenario commits fresh fixtures and one review/audit pair. */
@Execution(ExecutionMode.SAME_THREAD)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringJUnitConfig(DisposableWarehouseRequestRaceDiagnosticIT.Config.class)
class DisposableWarehouseRequestRaceDiagnosticIT {
    private static final String SCHEMA = "resolveai_v14_rehearsal";
    private static final String USER = "resolveai_v14_probe";
    private static final String URL = "jdbc:mysql://127.0.0.1:13308/" + SCHEMA
            + "?connectionTimeZone=%2B00:00&forceConnectionTimeZoneToSession=true&connectTimeout=3000&socketTimeout=25000&autoReconnect=false";

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @ComponentScan(basePackages = "com.resolveai.audit", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter({org.springframework.stereotype.Service.class,
                    org.springframework.stereotype.Repository.class}))
    @Import({CurrentRoleGuard.class, WarehouseReviewAuthorization.class, WarehouseReviewLocks.class,
            WarehouseReceiptReviewRepository.class, WarehouseReviewRecordingService.class})
    static class Config {
        @Bean
        DataSource dataSource() {
            WarehouseRequestLockObserver.guard();
            String password = System.getenv("V14_PROBE_PASSWORD");
            String uuid = System.getenv("V14_DISPOSABLE_SERVER_UUID");
            if (!"YES".equals(System.getenv("V14_RACE_DIAGNOSTIC_AUTHORIZED"))
                    || password == null || password.isBlank() || uuid == null || uuid.isBlank()) {
                throw new IllegalStateException("Authorized K3 diagnostic required");
            }
            var source = new AbstractDataSource() {
                @Override
                public Connection getConnection() throws SQLException {
                    var c = DriverManager.getConnection(URL, USER, password);
                    try (var statement = c.prepareStatement("""
                            SELECT DATABASE()='resolveai_v14_rehearsal'
                              AND CURRENT_USER()='resolveai_v14_probe@127.0.0.1'
                              AND @@port=13308 AND @@server_uuid=? AND VERSION()='26.7.0'
                              AND @@socket='/private/tmp/resolveai-v14-k2.z7BhHF4I/mysql.sock'
                              AND @@datadir='/private/tmp/resolveai-v14-k2.z7BhHF4I/data/'
                              AND @@bind_address='127.0.0.1' AND @@performance_schema=1
                              AND @@global.foreign_key_checks=1 AND @@session.foreign_key_checks=1
                              AND @@global.innodb_native_foreign_keys=0 AND @@session.time_zone='+00:00'
                            """)) {
                        statement.setString(1, uuid);
                        try (var row = statement.executeQuery()) {
                            if (!row.next() || !row.getBoolean(1)) {
                                throw new SQLException("Disposable identity mismatch");
                            }
                        }
                        return c;
                    } catch (SQLException failure) {
                        c.close();
                        throw failure;
                    }
                }

                @Override
                public Connection getConnection(String user, String secret) throws SQLException {
                    throw new SQLException("Credential overrides forbidden");
                }
            };
            return source;
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setPackagesToScan("com.resolveai.audit", "com.resolveai.procurement.review");
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.jdbc.time_zone", "UTC"));
            return factory;
        }

        @Bean
        JdbcTemplate jdbcTemplate(DataSource source) {
            return new JdbcTemplate(source);
        }

        @Bean
        JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
    }

    @Autowired WarehouseReviewRecorder recorder;
    @Autowired JdbcTemplate jdbc;
    @Autowired JpaTransactionManager manager;

    private TransactionTemplate owner() {
        var tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setTimeout(30);
        return tx;
    }

    private long record(long managerId, WarehouseReviewCommand command) {
        try {
            login(managerId);
            return recorder.recordMandatory(command);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private void verify(long grn, int expected) {
        assertThat(count("SELECT COUNT(*) FROM warehouse_receipt_review WHERE grn_id=?", grn)).isEqualTo(expected);
        assertThat(count("""
                SELECT COUNT(*) FROM audit_event WHERE action_type='RECEIPT_CONFLICT_REVIEWED'
                AND entity_type='GOODS_RECEIPT_NOTE' AND entity_id=?
                """, grn)).isEqualTo(expected);
        assertThat(count("""
                SELECT COUNT(*) FROM warehouse_receipt_review r JOIN audit_event a
                  ON a.source_reference=CONCAT('WAREHOUSE_RECEIPT_REVIEW:',r.receipt_review_id)
                WHERE r.grn_id=? AND a.actor_user_id=r.reviewed_by_user_id AND a.entity_id=r.grn_id
                AND a.outcome='SUCCESS'
                """, grn)).isEqualTo(expected);
    }

    private static final String IDENTITY = """
            SELECT CONNECTION_ID(),PS_CURRENT_THREAD_ID(),@@session.transaction_isolation,@@session.autocommit
            """;

    private record Identity(long connection, long thread, String isolation, boolean autoCommit) {
        static Identity read(ResultSet row) throws SQLException {
            return new Identity(row.getLong(1), row.getLong(2), row.getString(3), row.getBoolean(4));
        }
    }

    private Identity identity(String phase) {
        Identity bound = jdbc.queryForObject(IDENTITY, (row, n) -> Identity.read(row));
        var em = EntityManagerFactoryUtils.getTransactionalEntityManager(manager.getEntityManagerFactory());
        Identity physical = em.unwrap(Session.class).doReturningWork(connection -> {
            try (var query = connection.createStatement(); var row = query.executeQuery(IDENTITY)) {
                assertThat(row.next()).isTrue();
                return Identity.read(row);
            }
        });
        System.out.printf("%s JDBC=%s Hibernate=%s%n", phase, bound, physical);
        assertThat(bound).isEqualTo(physical);
        assertThat(bound.isolation()).isEqualTo("REPEATABLE-READ");
        assertThat(bound.autoCommit()).isFalse();
        assertThat(bound.thread()).isPositive();
        return bound;
    }

    private int completed;

    private void inventory(int n) {
        assertThat(count("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()")).isEqualTo(20);
        assertThat(count("SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE()"))
                .isEqualTo(32);
        assertThat(count("""
                SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema=DATABASE()
                AND constraint_type='CHECK' AND enforced='YES'
                """)).isEqualTo(100);
        assertThat(count("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(14);
        assertThat(count("SELECT COUNT(*) FROM flyway_schema_history WHERE version='14' AND checksum=-1260514716"))
                .isOne();
        var tables = List.of("app_user","audit_event","business_case","delivery_incident","evidence_reference",
                "flyway_schema_history","goods_receipt_note","purchase_order","role","supplier","user_role",
                "warehouse_receipt_review","goods_receipt_line","inventory_snapshot","procurement_invoice",
                "procurement_invoice_line","product","production_requirement","purchase_order_line","supplier_confirmation");
        int[] expected = {26+3*n,5+n,9+n,9+n,9+n,14,18+2*n,9+n,3,9+n,13+2*n,9+n,0,0,0,0,0,0,0,0};
        for (int i = 0; i < tables.size(); i++) {
            assertThat(count("SELECT COUNT(*) FROM `" + tables.get(i) + "`")).as(tables.get(i)).isEqualTo(expected[i]);
        }
        assertThat(count("""
                SELECT COUNT(*) FROM warehouse_receipt_review r JOIN warehouse_receipt_review s
                ON s.receipt_review_id>r.receipt_review_id AND (s.request_id=r.request_id
                OR (s.grn_id=r.grn_id AND s.review_revision=r.review_revision))
                """)).isZero();
    }

    private static final String STRICT = """
            SELECT COUNT(*) FROM performance_schema.data_lock_waits w
            JOIN performance_schema.threads a ON a.thread_id=w.blocking_thread_id
            JOIN performance_schema.threads b ON b.thread_id=w.requesting_thread_id
            WHERE a.processlist_id=? AND b.processlist_id=?
            """;

    private void strict(Connection observer, Identity a, Identity b) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        try (var query = observer.prepareStatement(STRICT)) {
            query.setLong(1, a.connection());
            query.setLong(2, b.connection());
            while (System.nanoTime() < deadline) {
                try (var rows = query.executeQuery()) {
                    if (rows.next() && rows.getLong(1) > 0 && System.nanoTime() < deadline) {
                        System.out.printf("Strict wait blocker=%d waiter=%d%n", a.connection(), b.connection());
                        return;
                    }
                }
                Thread.sleep(25);
            }
        }
        throw new AssertionError("No verified lock wait");
    }

    private record Outcome(Long id, Throwable failure) {
        static Outcome collect(String worker, Future<Long> future) {
            Outcome result;
            try {
                result = new Outcome(future.get(30, TimeUnit.SECONDS), null);
            } catch (ExecutionException e) {
                result = new Outcome(null, e.getCause());
            } catch (Exception e) {
                future.cancel(true);
                result = new Outcome(null, e);
            }
            Throwable error = result.failure();
            System.out.printf("%s result=%s exception=%s%n", worker, result.id(), error == null ? "none" :
                    error.getClass().getName() + ("Request already used".equals(error.getMessage())
                            ? " Request already used" : ""));
            return result;
        }

        void success() {
            if (failure != null) {
                throw new AssertionError("Unexpected worker failure " + failure.getClass().getName());
            }
            assertThat(id).isPositive();
        }

        void conflict() {
            assertThat(id).isNull();
            assertThat(failure != null).isTrue();
            assertThat(failure.getClass()).isEqualTo(WarehouseReviewConflictException.class);
            assertThat("Request already used".equals(failure.getMessage())).isTrue();
            assertThat(failure.getCause()).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"same", "other-grn", "other-grn-and-reviewer"})
    void race(String scenario) throws Exception {
        inventory(completed);
        try (var admin = new WarehouseRequestLockObserver();
             var observer = jdbc.getDataSource().getConnection()) {
            observer.setNetworkTimeout(Runnable::run, 2000);
            long observerId;
            try (var query = observer.createStatement(); var row = query.executeQuery(IDENTITY)) {
                assertThat(row.next()).isTrue();
                observerId = Identity.read(row).connection();
                System.out.println("Strict observer connection=" + observerId);
            }
            var f = owner().execute(s -> new WarehouseReviewFixtures(jdbc));
            long second = owner().execute(s -> f.manager());
            boolean replay = scenario.equals("same");
            long actor = scenario.equals("other-grn-and-reviewer") ? second : f.actor;
            var first = confirm(f.subject, 0, uuid());
            var next = replay ? first : confirm(f.other, 0, first.requestId());
            System.out.printf("Scenario=%s fixture=%s subject=%d other=%d%n", scenario, f.code, f.subject, f.other);

            var held = new CompletableFuture<Identity>();
            var ready = new CompletableFuture<Identity>();
            var release = new CountDownLatch(1);
            var pool = Executors.newFixedThreadPool(3, Thread.ofPlatform().daemon(true).factory());
            var failures = new CopyOnWriteArrayList<Throwable>();
            Future<Long> winner = pool.submit(() -> owner().execute(s -> {
                Identity before = identity("winner start");
                long id = record(f.actor, first);
                assertThat(identity("winner flushed")).isEqualTo(before);
                held.complete(before);
                try {
                    if (!release.await(20, TimeUnit.SECONDS)) {
                        throw new AssertionError("Release timed out");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted", e);
                }
                return id;
            }));
            Future<Long> waiting = pool.submit(() -> {
                held.get(10, TimeUnit.SECONDS);
                return owner().execute(s -> {
                    // First application-table read fixes the pre-commit snapshot.
                    assertThat(count("SELECT COUNT(*) FROM warehouse_receipt_review WHERE grn_id=?", f.subject)).isZero();
                    Identity before = identity("waiter snapshot");
                    ready.complete(before);
                    try {
                        return record(actor, next);
                    } finally {
                        // Report identity loss independently, even when the recorder already threw.
                        try {
                            assertThat(identity("waiter returning")).isEqualTo(before);
                        } catch (Throwable identityFailure) {
                            failures.add(identityFailure);
                            s.setRollbackOnly();
                        }
                    }
                });
            });

            var stopSampling = new CountDownLatch(1);
            Future<?> sampling = null;
            try {
                Identity a = held.get(10, TimeUnit.SECONDS);
                Identity b = ready.get(5, TimeUnit.SECONDS);
                assertThat(a.connection()).isNotIn(b.connection(), observerId);
                assertThat(b.connection()).isNotEqualTo(observerId);
                assertThat(a.thread()).isNotEqualTo(b.thread());
                sampling = pool.submit(() -> {
                    do {
                        admin.sample(a.connection(), b.connection());
                    } while (!stopSampling.await(100, TimeUnit.MILLISECONDS));
                    return null;
                });
                strict(observer, a, b);
            } catch (Throwable failure) {
                failures.add(failure);
            } finally {
                stopSampling.countDown();
                try {
                    if (sampling != null) {
                        sampling.get(3, TimeUnit.SECONDS);
                    }
                } catch (Exception failure) {
                    failures.add(failure);
                } finally {
                    release.countDown();
                }
            }
            Outcome committed = Outcome.collect("winner", winner);
            Outcome competing = Outcome.collect("waiter", waiting);
            pool.shutdownNow();
            try {
                if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
                    failures.add(new AssertionError("Worker cleanup timeout"));
                }
            } catch (InterruptedException failure) {
                failures.add(failure);
                Thread.currentThread().interrupt();
            }

            // A failed observation still leaves committed fixtures. Gate the next case on actual inventory.
            completed++;
            assertAll(scenario,
                    () -> assertAll(failures.stream().map(error -> () -> { throw error; })),
                    committed::success,
                    () -> {
                        if (replay) {
                            competing.success();
                            assertThat(competing.id()).isEqualTo(committed.id());
                        } else {
                            competing.conflict();
                        }
                    },
                    () -> verify(f.subject, 1),
                    () -> verify(f.other, 0),
                    () -> assertThat(count("""
                            SELECT COUNT(*) FROM warehouse_receipt_review WHERE request_id=? AND grn_id=?
                            AND reviewed_by_user_id=? AND review_revision=1 AND receipt_review_id=?
                            """, first.requestId(), f.subject, f.actor, committed.id())).isOne(),
                    () -> inventory(completed));
        }
    }
}
