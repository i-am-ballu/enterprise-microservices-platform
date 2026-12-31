package com.resolveai.procurement.review;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;

import static org.assertj.core.api.Assertions.*;

class ReceiptAssessmentServiceTest {
    private final ReceiptAssessmentService service = new ReceiptAssessmentService(null, null);

    @ParameterizedTest
    @CsvSource({"true,4", "false,0", "false,1", "false,2", "false,8"})
    void rejectsNonSnapshotConnections(boolean autoCommit, int isolation) {
        assertThatThrownBy(() -> ReceiptAssessmentService.verifySnapshot(autoCommit, isolation))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void acceptsRepeatableRead() {
        assertThatCode(() -> ReceiptAssessmentService.verifySnapshot(false, Connection.TRANSACTION_REPEATABLE_READ))
                .doesNotThrowAnyException();
    }

    @Test
    void missingTransactionFailsBeforeAccess() {
        assertThatThrownBy(() -> service.assess(1, null)).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @CsvSource({"0,", "-1,", "1,0", "1,-1"})
    void rejectsInvalidScope(long order, Long line) {
        assertThatThrownBy(() -> service.assess(order, line)).isInstanceOf(IllegalArgumentException.class);
    }

    private ReceiptAssessment assessWith(ReceiptAssessmentReader reader) {
        var assessment = new ReceiptAssessmentService(mock(JdbcTemplate.class), reader);
        boolean active = TransactionSynchronizationManager.isActualTransactionActive();
        try {
            TransactionSynchronizationManager.setActualTransactionActive(true);
            return assessment.assess(1, null);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(active);
        }
    }

    @Test
    void missingOrderStopsAtContextLookup() {
        var jdbc = mock(JdbcTemplate.class);
        var reader = new ReceiptAssessmentReader(jdbc, null);
        assertThat(reader.read(1)).isEmpty();
        assertThat(mockingDetails(jdbc).getInvocations()).hasSize(1);
    }

    @Test
    void serviceOwnsUnknownOrderError() {
        var reader = mock(ReceiptAssessmentReader.class);
        when(reader.read(1)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> assessWith(reader))
                .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("Unknown order");
    }

    @Test
    void existingOrderWithoutLinesIsStillAnAssessment() {
        var reader = mock(ReceiptAssessmentReader.class);
        when(reader.read(1)).thenReturn(Optional.of(new ReceiptSnapshot(1, 2, true, true,
                List.of(), List.of(), List.of(), List.of())));
        var result = assessWith(reader);
        assertThat(result.orderId()).isEqualTo(1);
        assertThat(result.status()).isEqualTo(ReceiptAssessment.Status.INSUFFICIENT_EVIDENCE);
        assertThat(result.reasons()).contains(ReceiptAssessment.Reason.NO_ORDER_LINES);
    }

    @Test
    void persistenceFailurePropagatesUnchanged() {
        var reader = mock(ReceiptAssessmentReader.class);
        var failure = new InvalidDataAccessApiUsageException("Invalid projection");
        when(reader.read(1)).thenThrow(failure);
        assertThatThrownBy(() -> assessWith(reader)).isSameAs(failure);
    }
}
