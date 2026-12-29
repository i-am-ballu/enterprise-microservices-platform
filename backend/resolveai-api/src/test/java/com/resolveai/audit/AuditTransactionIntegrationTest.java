package com.resolveai.audit;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
class AuditTransactionIntegrationTest {
    @Autowired PlatformTransactionManager manager;
    @Autowired AuditRecorder recorder;
    @Autowired JdbcTemplate jdbc;
    private final UUID correlation = AuditEventCommand.newCorrelationId();

    private AuditEventCommand businessChange() {
        jdbc.update("""
                INSERT INTO app_user (username,password_hash,display_name,active)
                VALUES (?,?,'Transaction fixture',1)
                """, correlation.toString(), UUID.randomUUID().toString());
        Long user = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?",
                Long.class, correlation.toString());
        jdbc.update("""
                INSERT INTO business_case (case_number,title,created_by_user_id,status)
                VALUES (?,'Atomicity fixture',?,'OPEN')
                """, correlation.toString(), user);
        Long id = jdbc.queryForObject("SELECT business_case_id FROM business_case WHERE case_number=?",
                Long.class, correlation.toString());
        return new AuditEventCommand(id, AuditActorType.USER, user, AuditAction.BUSINESS_CASE_CREATED,
                id, correlation, null, null);
    }

    @AfterEach
    void noCommittedFixtures() {
        for (String predicate : new String[]{"app_user WHERE username=?", "business_case WHERE case_number=?",
                "audit_event WHERE correlation_id=?"}) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + predicate,
                    Integer.class, correlation.toString())).isZero();
        }
    }

    @Test
    void mandatoryRejectsNoTransactionBeforeMethodBody() {
        assertThat(AopUtils.isAopProxy(recorder)).isTrue();
        assertThatThrownBy(() -> recorder.recordMandatory(null)).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void refusesReadOnlyTransaction() {
        var tx = new TransactionTemplate(manager);
        tx.setReadOnly(true);
        assertThatIllegalStateException().isThrownBy(() -> tx.executeWithoutResult(status ->
                recorder.recordMandatory(null))).withMessageContaining("writable transaction");
    }

    @Test
    void rolledBackBusinessChangeAlsoRemovesFlushedEvent() {
        var abort = new IllegalStateException("Abort business operation");
        assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
            long event = recorder.recordMandatory(businessChange());
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM business_case b JOIN audit_event a USING (business_case_id)
                    WHERE a.audit_event_id=? AND b.case_number=?
                    """, Integer.class, event, correlation.toString())).isOne();
            throw abort;
        })).isSameAs(abort);
    }

    @Test
    void caughtValidationFailureMarksOuterTransactionForRollback() {
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            try {
                var command = businessChange();
                recorder.recordMandatory(command);
                assertThatIllegalArgumentException().isThrownBy(() -> recorder.recordMandatory(
                        new AuditEventCommand(command.businessCaseId(), AuditActorType.USER, null,
                                command.action(), command.entityId(), correlation, null, null)));
                assertThat(status.isRollbackOnly()).isTrue();
            } finally {
                status.setRollbackOnly();
            }
        });
    }

    @Test
    void missingActorFailsInsideMandatoryInsertAndMarksRollback() {
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            try {
                var command = businessChange();
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE user_id=?",
                        Integer.class, Long.MAX_VALUE)).isZero();
                AuditTestSupport.rejects(1452, "fk_audit_event_actor", () -> recorder.recordMandatory(
                        new AuditEventCommand(command.businessCaseId(), AuditActorType.USER, Long.MAX_VALUE,
                                command.action(), command.entityId(), correlation, null, null)));
                assertThat(status.isRollbackOnly()).isTrue();
            } finally {
                status.setRollbackOnly();
            }
        });
    }
}
