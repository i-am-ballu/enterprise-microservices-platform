package com.resolveai.procurement.review;

import com.resolveai.identity.service.CurrentRoleGuard;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionDefinition;

import java.util.concurrent.*;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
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
import org.junit.jupiter.api.function.Executable;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;

import static com.resolveai.procurement.review.WarehouseReviewFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/** Explicitly opt-in. A fresh dedicated server is required, never either application database. */
@SpringJUnitConfig(DisposableWarehouseReviewIT.Config.class)
class DisposableWarehouseReviewIT {
    private static final String SCHEMA = "resolveai_v14_rehearsal";
    private static final String USER = "resolveai_v14_probe";
    private static final String URL = "jdbc:mysql://127.0.0.1:13308/" + SCHEMA
            + "?connectionTimeZone=%2B00:00&forceConnectionTimeZoneToSession=true&connectTimeout=5000&socketTimeout=15000&autoReconnect=false";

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
            var target = WarehouseRequestLockObserver.Target.fresh(System.getenv());
            target.verify();
            String password = System.getenv("V14_PROBE_PASSWORD");
            String uuid = System.getenv("V14_DISPOSABLE_SERVER_UUID");
            if (!"YES".equals(System.getenv("V14_DISPOSABLE_AUTHORIZED"))
                    || password == null || password.isBlank() || uuid == null || uuid.isBlank()) {
                throw new IllegalStateException("Fresh authorized V14 rehearsal required");
            }
            var source = new AbstractDataSource() {
                @Override
                public Connection getConnection() throws SQLException {
                    var c = DriverManager.getConnection(URL, USER, password);
                    try (var statement = c.prepareStatement("""
                            SELECT DATABASE()='resolveai_v14_rehearsal'
                              AND CURRENT_USER()='resolveai_v14_probe@127.0.0.1'
                              AND @@port=13308 AND @@server_uuid=? AND VERSION()='26.7.0'
                              AND @@socket=? AND @@datadir=? AND @@pid_file=?
                              AND @@bind_address='127.0.0.1' AND @@performance_schema=1
                              AND @@global.foreign_key_checks=1 AND @@session.foreign_key_checks=1
                              AND @@global.innodb_native_foreign_keys=0 AND @@session.time_zone='+00:00'
                            """)) {
                        statement.setString(1, uuid);
                        statement.setString(2, target.directory() + "/mysql.sock");
                        statement.setString(3, target.directory() + "/data/");
                        statement.setString(4, target.directory() + "/mysql.pid");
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
            var observer = new JdbcTemplate(source);
            observer.queryForObject("SELECT COUNT(*) FROM performance_schema.data_lock_waits", Long.class);
            observer.queryForObject("SELECT COUNT(*) FROM performance_schema.threads", Long.class);
            assertThat(observer.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", Integer.class))
                    .isZero();
            Flyway.configure().dataSource(source).defaultSchema(SCHEMA).schemas(SCHEMA).createSchemas(false)
                    .cleanDisabled(true).baselineOnMigrate(false).target("14").load().migrate();
            assertThat(observer.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1",
                    Integer.class)).isEqualTo(14);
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

    private long connection() {
        String sql = "SELECT CONNECTION_ID(),@@session.transaction_isolation,@@session.autocommit";
        long id = jdbc.queryForObject(sql, (rows, n) -> {
            assertThat(rows.getString(2)).isEqualTo("REPEATABLE-READ");
            assertThat(rows.getBoolean(3)).isFalse();
            return rows.getLong(1);
        });
        var em = EntityManagerFactoryUtils.getTransactionalEntityManager(manager.getEntityManagerFactory());
        long physical = em.unwrap(Session.class).doReturningWork(c -> {
            try (var st = c.createStatement(); var rows = st.executeQuery(sql)) {
                assertThat(rows.next()).isTrue();
                return rows.getLong(1);
            }
        });
        assertThat(id).isPositive().isEqualTo(physical);
        return id;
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

    @Test
    void physicalRollbackThenCommit() {
        var f = owner().execute(s -> new WarehouseReviewFixtures(jdbc));
        var command = confirm(f.subject, 0, uuid());
        rejects(1062, "uq_purchase_order_number", () -> owner().executeWithoutResult(s -> {
            record(f.actor, command);
            verify(f.subject, 1);
            jdbc.update("""
                    INSERT INTO purchase_order(po_number,supplier_id,created_by_user_id,status,ordered_at,is_simulated)
                    SELECT po_number,supplier_id,created_by_user_id,status,ordered_at,is_simulated
                    FROM purchase_order WHERE purchase_order_id=?
                    """, f.order);
        }));
        verify(f.subject, 0);
        owner().executeWithoutResult(s -> record(f.actor, command));
        verify(f.subject, 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"grn","related_grn","evidence","reviewer"})
    void parentDeletion(String link) {
        var f = owner().execute(s -> {
            var data = new WarehouseReviewFixtures(jdbc);
            data.linked(data.user());
            return data;
        });
        String sql = switch (link) {
            case "grn" -> "DELETE FROM goods_receipt_note WHERE grn_id=?";
            case "related_grn" -> "DELETE FROM goods_receipt_note WHERE grn_id=?";
            case "evidence" -> "DELETE FROM evidence_reference WHERE evidence_reference_id=?";
            default -> "DELETE FROM app_user WHERE user_id=?";
        };
        long id = switch (link) {
            case "grn" -> f.subject;
            case "related_grn" -> f.other;
            case "evidence" -> f.evidence;
            default -> jdbc.queryForObject("SELECT reviewed_by_user_id FROM warehouse_receipt_review WHERE grn_id=?",
                    Long.class, f.subject);
        };
        rejects(1451, "fk_receipt_review_" + link, () -> owner().executeWithoutResult(s -> {
            s.setRollbackOnly();
            jdbc.update(sql, id);
        }));
    }

    @ParameterizedTest
    @ValueSource(strings = {"stale","replay","different-grn","rollback"})
    void simultaneousRequests(String scenario) throws Exception {
        var f = owner().execute(s -> new WarehouseReviewFixtures(jdbc));
        long secondActor = owner().execute(s -> f.manager());
        var first = confirm(f.subject, 0, uuid());
        var next = switch (scenario) {
            case "replay" -> first;
            case "different-grn" -> confirm(f.other, 0, first.requestId());
            default -> confirm(f.subject, 0, uuid());
        };

        var held = new CompletableFuture<Long>();
        var contender = new CompletableFuture<Long>();
        var release = new CompletableFuture<Boolean>();
        var failures = new CopyOnWriteArrayList<Throwable>();
        var scope = WarehouseRequestLockObserver.Scope.forScenario(scenario);
        try (var observer = WarehouseRequestLockObserver.acceptance()) {
            var pool = Executors.newFixedThreadPool(2, Thread.ofPlatform().daemon(true).factory());
            // try-with-resources preserves a grouped assertion if cleanup also fails.
            try (AutoCloseable cleanup = () -> {
                release.complete(false);
                pool.shutdownNow();
                if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
                    throw new AssertionError("Worker cleanup timeout");
                }
            }) {
                Future<Long> winner = pool.submit(() -> owner().execute(s -> {
                    long connection = connection();
                    long result = record(f.actor, first);
                    assertThat(connection()).isEqualTo(connection);
                    held.complete(connection);
                    // An exceptional timeout escapes the owner transaction and forces rollback.
                    if (!release.orTimeout(15, TimeUnit.SECONDS).join()) {
                        s.setRollbackOnly();
                    }
                    return result;
                }));
                Future<Long> waiting = pool.submit(() -> {
                    held.get(10, TimeUnit.SECONDS);
                    return owner().execute(s -> {
                        // First ordinary read deliberately fixes an older consistent snapshot.
                        assertThat(count("SELECT COUNT(*) FROM warehouse_receipt_review WHERE grn_id=?", f.subject))
                                .isZero();
                        long connection = connection();
                        contender.complete(connection);
                        try {
                            return record(scenario.equals("replay") ? f.actor : secondActor, next);
                        } finally {
                            try {
                                assertThat(connection()).isEqualTo(connection);
                            } catch (Throwable failure) {
                                failures.add(failure);
                                s.setRollbackOnly();
                            }
                        }
                    });
                });
                var result = observeAndCollect(() -> {
                    long blocker = held.get(10, TimeUnit.SECONDS);
                    long waiter = contender.get(5, TimeUnit.SECONDS);
                    observer.await(new WarehouseRequestLockObserver.Dependency(blocker, waiter, scope));
                }, release, !scenario.equals("rollback"), winner, waiting);

                assertAll(scenario,
                        result::verifyObservation,
                        result.winner()::success,
                        () -> result.verifyContender(scenario),
                        () -> assertAll(failures.stream().map(error -> () -> { throw error; })),
                        // Main thread has no owner transaction. These queries use new physical connections.
                        () -> verify(f.subject, 1),
                        () -> verify(f.other, 0),
                        () -> {
                            Long expected = scenario.equals("rollback") ? result.contender().id() : result.winner().id();
                            assertThat(count("""
                                    SELECT COUNT(*) FROM warehouse_receipt_review
                                    WHERE grn_id=? AND receipt_review_id=? AND review_revision=1 AND request_id=?
                                    """, f.subject, expected, scenario.equals("rollback") ? next.requestId() : first.requestId()))
                                    .isOne();
                        });
            }
        }
    }

    record Outcome(Long id, Throwable error) {
        static Outcome collect(Future<Long> worker) {
            try {
                return new Outcome(worker.get(10, TimeUnit.SECONDS), null);
            } catch (ExecutionException failure) {
                return new Outcome(null, failure.getCause());
            } catch (InterruptedException | TimeoutException | CancellationException failure) {
                worker.cancel(true);
                return new Outcome(null, failure);
            }
        }

        void success() {
            if (error != null) {
                throw new AssertionError("Unexpected worker failure", error);
            }
            assertThat(id).isPositive();
        }
    }

    record Race(Throwable observation, Outcome winner, Outcome contender) {
        void verifyObservation() throws Throwable {
            if (observation != null) {
                throw observation;
            }
        }

        void verifyContender(String scenario) {
            switch (scenario) {
                case "replay", "rollback" -> {
                    contender.success();
                    if (scenario.equals("replay")) {
                        assertThat(contender.id()).isEqualTo(winner.id());
                    } else {
                        assertThat(contender.id()).isNotEqualTo(winner.id());
                    }
                }
                case "stale", "different-grn" -> {
                    assertThat(contender.id()).isNull();
                    assertThat(contender.error()).isExactlyInstanceOf(WarehouseReviewConflictException.class)
                            .hasMessage(scenario.equals("stale") ? "Stale review revision" : "Request already used")
                            .hasNoCause();
                }
                default -> throw new IllegalArgumentException("Unknown race");
            }
        }
    }

    static Race observeAndCollect(Executable observation, CompletableFuture<Boolean> release,
                                  boolean commit, Future<Long> winner, Future<Long> waiting) {
        Throwable error = null;
        try {
            observation.execute();
        } catch (Throwable failure) {
            error = failure;
        } finally {
            release.complete(commit);
        }
        Outcome first = Outcome.collect(winner);
        Outcome second = Outcome.collect(waiting);
        System.out.printf("Winner=%s contender=%s%n", description(first), description(second));
        return new Race(error, first, second);
    }

    private static String description(Outcome result) {
        return result.error() == null ? "review " + result.id() : result.error().getClass().getName();
    }
}
