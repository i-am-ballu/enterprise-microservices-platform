package com.resolveai.procurement.review;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import com.resolveai.audit.AuditRecorder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.resolveai.procurement.review.WarehouseReviewFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
class WarehouseReviewTransactionIntegrationTest {
    @Autowired WarehouseReviewRecorder recorder;
    @Autowired PlatformTransactionManager manager;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean AuditRecorder audit;

    @Test
    void noOwner() {
        assertThatThrownBy(() -> recorder.recordMandatory(confirm(1, 0, uuid())))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void readOnlyOwner() {
        var tx = new TransactionTemplate(manager);
        tx.setReadOnly(true);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> recorder.recordMandatory(confirm(1, 0, uuid()))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Writable");
    }

    @Test
    void mandatoryAuditFailureMarksOwnerRollbackOnly() {
        doThrow(new IllegalStateException("Audit unavailable")).when(audit).recordMandatory(any());
        var tx = new TransactionTemplate(manager);
        var fixture = tx.execute(s -> {
            try {
                var f = new WarehouseReviewFixtures(jdbc);
                login(f.actor);
                assertThatThrownBy(() -> recorder.recordMandatory(confirm(f.subject, 0, uuid())))
                        .isInstanceOf(IllegalStateException.class).hasMessage("Audit unavailable");
                assertThat(s.isRollbackOnly()).isTrue();
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM warehouse_receipt_review WHERE grn_id=?",
                        Integer.class, f.subject)).isOne();
                return f;
            } finally {
                s.setRollbackOnly();
                SecurityContextHolder.clearContext();
            }
        });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM warehouse_receipt_review WHERE grn_id=?",
                Integer.class, fixture.subject)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE po_number=?",
                Integer.class, fixture.code)).isZero();
    }
}
