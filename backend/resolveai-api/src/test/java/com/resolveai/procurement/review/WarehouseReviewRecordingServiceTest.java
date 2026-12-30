package com.resolveai.procurement.review;

import com.resolveai.audit.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import static com.resolveai.procurement.entity.GoodsReceiptDocumentStatus.POSTED;
import static com.resolveai.procurement.review.WarehouseReviewFixtures.*;
import static com.resolveai.procurement.review.WarehouseReviewOutcome.UNRESOLVED;
import static com.resolveai.procurement.review.WarehouseReviewReason.CONFLICTING_RECEIPT_DETAILS;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WarehouseReviewRecordingServiceTest {
    final WarehouseReviewAuthorization auth = mock(WarehouseReviewAuthorization.class);
    final WarehouseReviewLocks locks = mock(WarehouseReviewLocks.class);
    final WarehouseReceiptReviewRepository reviews = mock(WarehouseReceiptReviewRepository.class);
    final AuditRecorder audit = mock(AuditRecorder.class);
    final WarehouseReviewRecorder service = new WarehouseReviewRecordingService(auth, locks, reviews, audit);

    WarehouseReviewRecordingServiceTest() {
        when(auth.authenticatedReviewer()).thenReturn(9L);
        for (long id : new long[]{1,2}) {
            when(locks.lock(id)).thenReturn(new GoodsReceiptNoteView(id, 3, 4, true, 5, POSTED,
                    null, null, "GRN-" + id, 1));
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {1,2})
    void lockOrderPrecedesRevisionAndAudit(long subject) {
        var command = new WarehouseReviewCommand(subject, 3 - subject, null, 0, UNRESOLVED,
                CONFLICTING_RECEIPT_DETAILS, uuid());
        when(reviews.append(any())).thenReturn(7L);
        when(audit.recordMandatory(any())).thenReturn(8L);
        assertThat(service.recordMandatory(command)).isEqualTo(7);
        var sequence = inOrder(locks, reviews, audit);
        sequence.verify(locks).lock(1);
        sequence.verify(locks).lock(2);
        sequence.verify(reviews).findByRequestIdForUpdate(command.requestId());
        sequence.verify(locks).verifyRevision(subject, 0);
        sequence.verify(reviews).append(any());
        var event = ArgumentCaptor.forClass(AuditEventCommand.class);
        sequence.verify(audit).recordMandatory(event.capture());
        assertThat(event.getValue().entityId()).isEqualTo(subject);
        assertThat(event.getValue().actorUserId()).isEqualTo(9);
        assertThat(event.getValue().action()).isEqualTo(AuditAction.RECEIPT_CONFLICT_REVIEWED);
        assertThat(event.getValue().source()).isEqualTo(
                new AuditEventCommand.Source(AuditEntityType.WAREHOUSE_RECEIPT_REVIEW, 7L));
    }

    @Test
    void uniquenessRaceEscapesWithoutRecoveryOrAudit() {
        var failure = new DuplicateKeyException("request collision");
        when(reviews.append(any())).thenThrow(failure);
        assertThatThrownBy(() -> service.recordMandatory(confirm(1, 0, uuid()))).isSameAs(failure);
        verify(reviews, times(1)).findByRequestIdForUpdate(any());
        verifyNoInteractions(audit);
    }

    @Test
    void missingAuditIdentityIsFatal() {
        when(reviews.append(any())).thenReturn(7L);
        assertThatIllegalStateException().isThrownBy(() -> service.recordMandatory(confirm(1, 0, uuid())))
                .withMessage("Missing mandatory review audit");
    }
}
