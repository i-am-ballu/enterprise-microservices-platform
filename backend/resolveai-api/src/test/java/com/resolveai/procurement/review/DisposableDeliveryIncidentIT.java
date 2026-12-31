package com.resolveai.procurement.review;

import com.resolveai.audit.*;
import com.resolveai.identity.service.CurrentRoleGuard;
import com.resolveai.incident.detection.DeliveryIncidentCreator;
import com.resolveai.procurement.assessment.*;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;

import static com.resolveai.incident.detection.DeliveryIncidentCreator.Status.*;
import static com.resolveai.procurement.review.WarehouseRequestLockObserver.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertAll;

/** Fresh disposable only. Real owner transactions, committed fixtures and independent observer. */
@SpringJUnitConfig(DisposableDeliveryIncidentIT.Config.class)
class DisposableDeliveryIncidentIT {
    private static final class InjectedFailure extends RuntimeException {}
    private static final ThreadLocal<Gate> HOOK = new ThreadLocal<>();
    private static class Gate {
        final CompletableFuture<Long> connection = new CompletableFuture<>();
        final CompletableFuture<Boolean> release = new CompletableFuture<>();
        final CompletableFuture<Boolean> ready = new CompletableFuture<>();
        boolean hold;
        boolean invalidEvidence;

        void waitForRelease() {
            ready.complete(true);
            if (!release.orTimeout(15, SECONDS).join()) throw new InjectedFailure();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @EnableJpaRepositories("com.resolveai.incident.repository")
    @ComponentScan(basePackages = {"com.resolveai.audit", "com.resolveai.evidence",
            "com.resolveai.incident.detection", "com.resolveai.procurement.assessment",
            "com.resolveai.procurement.review"}, useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(org.springframework.stereotype.Component.class),
            excludeFilters = @ComponentScan.Filter(Configuration.class))
    @Import(CurrentRoleGuard.class)
    static class Config {
        @Bean
        DataSource dataSource() {
            if (!"YES".equals(System.getenv("INCIDENT_DISPOSABLE_AUTHORIZED"))
                    || "c3083b78-03ac-11f2-a18a-81306d8f89fd".equals(System.getenv("V14_DISPOSABLE_SERVER_UUID"))) {
                throw new IllegalStateException("Fresh incident rehearsal authorization required");
            }
            return new DisposableWarehouseReviewIT.Config().dataSource();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setPackagesToScan("com.resolveai.audit", "com.resolveai.procurement.review",
                    "com.resolveai.incident.entity", "com.resolveai.evidence");
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.jdbc.time_zone", "UTC"));
            return factory;
        }

        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) { return new JpaTransactionManager(emf); }
        @Bean JdbcTemplate jdbcTemplate(DataSource source) { return new JdbcTemplate(source); }
        @Bean NamedParameterJdbcTemplate named(JdbcTemplate jdbc) { return new NamedParameterJdbcTemplate(jdbc); }

        @Bean @Primary
        IncidentSourceLocks observedLocks(JdbcTemplate jdbc, @Qualifier("incidentSourceLocks") IncidentSourceLocks delegate) {
            return new IncidentSourceLocks(jdbc) {
                @Override public Set<Long> lock(long order, long line) {
                    var gate = HOOK.get();
                    if (gate != null) gate.connection.complete(connectionId(jdbc));
                    return delegate.lock(order, line);
                }
            };
        }

        @Bean @Primary
        AuditRecorder observedAudit(@Qualifier("auditRecordingService") AuditRecorder delegate, JdbcTemplate jdbc) {
            return command -> {
                var id = delegate.recordMandatory(command);
                var gate = HOOK.get();
                if (gate != null && gate.invalidEvidence && command.action() == AuditAction.DELIVERY_INCIDENT_CREATED) {
                    jdbc.update("""
                            INSERT INTO evidence_reference(delivery_incident_id, source_type, source_record_id,
                            evidence_role, source_label, is_simulated, validity_state)
                            VALUES (?, 'PURCHASE_ORDER', '0', 'ORDER_CONTEXT', 'Fixture', 1, 'VALID')
                            """, command.entityId());
                }
                if (gate != null && command.action() == AuditAction.INCIDENT_EVIDENCE_CORRELATED) {
                    assertThat(connectionId(jdbc)).isEqualTo(gate.connection.join());
                    if (gate.hold) gate.waitForRelease();
                }
                return id;
            };
        }
    }

    @Autowired WarehouseReviewRecorder recorder;
    @Autowired DeliveryIncidentCreator service;
    @Autowired JdbcTemplate jdbc;
    @Autowired JpaTransactionManager manager;
    private IncidentFixture f;

    private static long connectionId(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class);
    }

    @BeforeEach
    void setup() {
        f = new TransactionTemplate(manager).execute(s -> new IncidentFixture(jdbc));
    }

    private DeliveryIncidentCreator.Result create(long line, Gate gate) {
        HOOK.set(gate);
        f.login();
        try {
            return service.create(f.order, line);
        } finally {
            HOOK.remove();
            SecurityContextHolder.clearContext();
        }
    }

    private void verify(int count) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM business_case WHERE created_by_user_id=?",
                Integer.class, f.actor)).isEqualTo(count);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery_incident WHERE purchase_order_id=?",
                Integer.class, f.order)).isEqualTo(count);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM delivery_incident i JOIN evidence_reference e
                ON e.delivery_incident_id=i.delivery_incident_id WHERE i.purchase_order_id=?
                """, Integer.class, f.order)).isEqualTo(5 * count);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE actor_user_id=?",
                Integer.class, f.actor)).isEqualTo(3 * count);
    }

    @ParameterizedTest
    @ValueSource(strings = {"review", "revocation"})
    void currentDecisionAfterCommit(String scenario) throws Exception {
        boolean review = scenario.equals("review");
        long reviewer = review ? new TransactionTemplate(manager).execute(tx -> {
            long id = f.user();
            assertThat(jdbc.update("""
                    INSERT INTO user_role(user_id,role_id)
                    SELECT ?,role_id FROM `role` WHERE role_code='WAREHOUSE_MANAGER'
                    """, id)).isOne();
            return id;
        }) : 0L;
        var first = new Gate();
        var authenticated = new CompletableFuture<Boolean>();
        var waiter = new CompletableFuture<Long>();
        var pool = Executors.newFixedThreadPool(2);
        // The first role check can block before IncidentSourceLocks is reached.
        var listener = new org.springframework.transaction.TransactionExecutionListener() {
            @Override
            public void afterBegin(org.springframework.transaction.TransactionExecution tx, Throwable failure) {
                if (failure == null && HOOK.get() == first) waiter.complete(connectionId(jdbc));
            }
        };
        manager.addListener(listener);
        try (var observer = acceptance()) {
            var contender = pool.submit(() -> {
                try {
                    f.login();
                    authenticated.complete(true);
                    first.ready.get(10, SECONDS);
                    HOOK.set(first);
                    return service.create(f.order, f.line);
                } finally {
                    HOOK.remove();
                    SecurityContextHolder.clearContext();
                }
            });
            var winner = pool.submit(() -> {
                authenticated.get(10, SECONDS);
                try {
                    if (review) WarehouseReviewFixtures.login(reviewer);
                    return new TransactionTemplate(manager).execute(tx -> {
                        first.connection.complete(connectionId(jdbc));
                        long id = 0;
                        if (review) {
                            id = recorder.recordMandatory(new WarehouseReviewCommand(f.grn, null, null, 0,
                                    WarehouseReviewOutcome.UNRESOLVED, WarehouseReviewReason.CONFLICTING_RECEIPT_DETAILS,
                                    WarehouseReviewFixtures.uuid()));
                        } else {
                            assertThat(jdbc.update("""
                                    DELETE FROM user_role WHERE user_id=? AND role_id=(
                                    SELECT role_id FROM `role` WHERE role_code='PROCUREMENT_EXECUTIVE')
                                    """, f.actor)).isOne();
                        }
                        first.waitForRelease();
                        return id;
                    });
                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
            Throwable observation = null;
            try {
                observer.await(new Dependency(first.connection.get(10, SECONDS), waiter.get(10, SECONDS),
                        review ? Scope.GRN : Scope.MEMBERSHIP));
            } catch (Throwable failure) {
                observation = failure;
            } finally {
                first.release.complete(true);
            }
            Throwable error = observation;
            assertAll(
                    () -> { if (error != null) throw error; },
                    () -> {
                        long id = winner.get(20, SECONDS);
                        if (review) {
                            assertThat(id).isPositive();
                            assertThat(jdbc.queryForObject("""
                                    SELECT COUNT(*) FROM warehouse_receipt_review r JOIN audit_event a
                                    ON a.source_reference=CONCAT('WAREHOUSE_RECEIPT_REVIEW:',r.receipt_review_id)
                                    WHERE r.receipt_review_id=? AND r.grn_id=? AND r.review_outcome='UNRESOLVED'
                                    AND r.review_revision=1 AND r.reviewed_by_user_id=? AND a.actor_user_id=?
                                    AND a.entity_type='GOODS_RECEIPT_NOTE' AND a.entity_id=r.grn_id
                                    AND a.action_type='RECEIPT_CONFLICT_REVIEWED' AND a.outcome='SUCCESS'
                                    """, Integer.class, id, f.grn, reviewer, reviewer)).isOne();
                        } else {
                            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_role WHERE user_id=?",
                                    Integer.class, f.actor)).isZero();
                        }
                    },
                    () -> {
                        if (review) {
                            assertThat(contender.get(20, SECONDS).status()).isEqualTo(REVIEW_REQUIRED);
                        } else {
                            assertThatThrownBy(() -> contender.get(20, SECONDS))
                                    .isExactlyInstanceOf(ExecutionException.class).cause()
                                    .isExactlyInstanceOf(org.springframework.security.access.AccessDeniedException.class)
                                    .hasMessage("Current role required");
                        }
                    },
                    () -> verify(0));
        } finally {
            first.release.complete(false);
            pool.shutdownNow();
            manager.getTransactionExecutionListeners().remove(listener);
            assertThat(pool.awaitTermination(20, SECONDS)).isTrue();
        }
    }

    @Test
    void replayThenDisappearance() {
        var first = create(f.line, null);
        assertThat(first.status()).isEqualTo(CREATED);
        var again = create(f.line, null);
        assertThat(again.status()).isEqualTo(ALREADY_OPEN);
        assertThat(again.businessCaseId()).isEqualTo(first.businessCaseId());
        assertThat(again.incidentId()).isEqualTo(first.incidentId());
        new TransactionTemplate(manager).executeWithoutResult(s -> f.receipt(f.line, 300));
        assertThat(create(f.line, null).status()).isEqualTo(NO_SUPPORTED_DISCREPANCY);
        verify(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM delivery_incident WHERE delivery_incident_id=? AND status='OPEN'
                AND resolved_at IS NULL AND resolution_summary IS NULL
                """, Integer.class, first.incidentId())).isOne();
    }

    @Test
    void invalidEvidenceRollsBackCaseIncidentAndAudits() {
        var gate = new Gate();
        gate.invalidEvidence = true;
        assertThatThrownBy(() -> create(f.line, gate))
                .isInstanceOf(org.springframework.dao.DataAccessException.class)
                .rootCause().isInstanceOfSatisfying(java.sql.SQLException.class, sql -> {
                    assertThat(sql.getSQLState()).isEqualTo("HY000");
                    assertThat(sql.getErrorCode()).isEqualTo(3819);
                    assertThat(sql.getMessage()).contains("chk_evidence_reference_source_id");
                });
        verify(0);
    }

    @Test
    void lateAuditRollback() {
        var gate = new Gate();
        gate.hold = true;
        gate.release.complete(false);
        assertThatThrownBy(() -> create(f.line, gate)).isExactlyInstanceOf(InjectedFailure.class);
        verify(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"same", "different-line", "rollback", "receipt"})
    void contention(String scenario) throws Exception {
        boolean rollback = scenario.equals("rollback");
        boolean receipt = scenario.equals("receipt");
        boolean separate = scenario.equals("different-line");
        long target = separate ? new TransactionTemplate(manager).execute(s -> {
            long second = f.addLine(2);
            f.receipt(second, 700);
            return second;
        }) : f.line;
        var first = new Gate();
        var second = new Gate();
        first.hold = true;
        var pool = Executors.newFixedThreadPool(2);
        try (var observer = acceptance()) {
            Future<DeliveryIncidentCreator.Result> winner = pool.submit(() -> {
                if (!receipt) return create(f.line, first);
                new TransactionTemplate(manager).executeWithoutResult(s -> {
                    jdbc.queryForObject("SELECT grn_id FROM goods_receipt_note WHERE grn_id=? FOR UPDATE",
                            Long.class, f.grn);
                    f.receipt(f.line, 300);
                    first.connection.complete(connectionId(jdbc));
                    first.waitForRelease();
                });
                return null;
            });
            var contender = pool.submit(() -> {
                first.ready.get(10, SECONDS);
                return create(target, second);
            });
            Throwable observation = null;
            try {
                observer.await(new Dependency(first.connection.get(10, SECONDS), second.connection.get(10, SECONDS),
                        receipt ? Scope.GRN : Scope.INCIDENT_HEADER));
            } catch (Throwable failure) {
                observation = failure;
            } finally {
                first.release.complete(!rollback);
            }
            Throwable error = observation;
            assertAll(
                    () -> { if (error != null) throw error; },
                    () -> {
                        if (rollback) {
                            assertThatThrownBy(() -> winner.get(20, SECONDS)).isExactlyInstanceOf(ExecutionException.class)
                                    .hasCauseExactlyInstanceOf(InjectedFailure.class);
                        } else if (receipt) assertThat(winner.get(20, SECONDS)).isNull();
                        else assertThat(winner.get(20, SECONDS).status()).isEqualTo(CREATED);
                    },
                    () -> {
                        var result = contender.get(20, SECONDS);
                        assertThat(result.status()).isEqualTo(receipt ? NO_SUPPORTED_DISCREPANCY
                                : rollback || separate ? CREATED : ALREADY_OPEN);
                        if (!receipt && !rollback) {
                            var original = winner.get(1, SECONDS);
                            if (separate) {
                                assertThat(result.incidentId()).isNotEqualTo(original.incidentId());
                                assertThat(result.businessCaseId()).isNotEqualTo(original.businessCaseId());
                            } else {
                                assertThat(result.incidentId()).isEqualTo(original.incidentId());
                                assertThat(result.businessCaseId()).isEqualTo(original.businessCaseId());
                            }
                        }
                    },
                    () -> verify(receipt ? 0 : separate ? 2 : 1));
        } finally {
            first.release.complete(false);
            pool.shutdownNow();
            assertThat(pool.awaitTermination(20, SECONDS)).isTrue();
        }
    }
}
