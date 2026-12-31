package com.resolveai.procurement.review;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;

/** Internal to Procurement. Existing transactions must supply the same snapshot semantics. */
@Service
class ReceiptAssessmentService {
    private final JdbcTemplate jdbc;
    private final ReceiptAssessmentReader reader;

    ReceiptAssessmentService(JdbcTemplate jdbc, ReceiptAssessmentReader reader) {
        this.jdbc = jdbc;
        this.reader = reader;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReceiptAssessment assess(long orderId, Long poLineId) {
        if (orderId <= 0 || (poLineId != null && poLineId <= 0)) {
            throw new IllegalArgumentException("Positive order and line IDs required");
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Missing assessment transaction");
        }
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            verifySnapshot(connection.getAutoCommit(), connection.getTransactionIsolation());
            return null;
        });
        var snapshot = reader.read(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown order"));
        return ReceiptEvaluator.assess(snapshot, poLineId);
    }

    static void verifySnapshot(boolean autoCommit, int isolation) {
        if (autoCommit || isolation != Connection.TRANSACTION_REPEATABLE_READ) {
            throw new IllegalStateException("A repeatable-read transaction is required");
        }
    }
}
