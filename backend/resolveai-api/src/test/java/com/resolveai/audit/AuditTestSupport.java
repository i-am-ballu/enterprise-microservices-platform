package com.resolveai.audit;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
@Transactional
abstract class AuditTestSupport {
    @Autowired JdbcTemplate jdbc;
    @Autowired AuditRecorder recorder;
    @Autowired AuditEventRepository events;
    @PersistenceContext EntityManager em;

    final UUID correlation = AuditEventCommand.newCorrelationId();
    final String code = correlation.toString();
    Long user;
    Long caseId;

    @BeforeEach
    void parents() {
        jdbc.update("""
                INSERT INTO app_user (username,password_hash,display_name,active)
                VALUES (?,?,'Audit fixture',1)
                """, code, UUID.randomUUID().toString());
        user = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username=?", Long.class, code);
        jdbc.update("""
                INSERT INTO business_case (case_number,title,created_by_user_id,status)
                VALUES (?,'Audit fixture',?,'OPEN')
                """, code, user);
        caseId = jdbc.queryForObject("SELECT business_case_id FROM business_case WHERE case_number=?", Long.class, code);
    }

    AuditEventCommand command() {
        return new AuditEventCommand(caseId, AuditActorType.USER, user, AuditAction.BUSINESS_CASE_CREATED,
                caseId, correlation, new AuditEventCommand.Source(AuditEntityType.BUSINESS_CASE, caseId), null);
    }

    static void rejects(int code, String name, Runnable operation) {
        Throwable failure = catchThrowable(operation::run);
        assertThat(failure).isNotNull();
        while (!(failure instanceof SQLException) && failure.getCause() != null) {
            failure = failure.getCause();
        }
        assertThat(failure).isInstanceOf(SQLException.class);
        SQLException sql = (SQLException) failure;
        assertThat(sql.getErrorCode()).isEqualTo(code);
        assertThat(sql.getMessage()).containsPattern("\\b" + name + "\\b");
        if (code == 1451 || code == 1452) {
            assertThat(sql.getSQLState()).isEqualTo("23000");
        }
    }

    @AfterTransaction
    void verifyRollback() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE correlation_id=?",
                Integer.class, code)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM business_case WHERE case_number=?",
                Integer.class, code)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE username=?",
                Integer.class, code)).isZero();
    }
}
