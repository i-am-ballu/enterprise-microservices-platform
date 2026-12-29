package com.resolveai.audit;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuditRecordingServiceTest {
    private final AuditEventRepository events = mock(AuditEventRepository.class);
    private final AuditRecorder recorder = new AuditRecordingService(events);
    private final AuditEventCommand command = new AuditEventCommand(1L, AuditActorType.USER, 2L,
            AuditAction.BUSINESS_CASE_CREATED, 1L, AuditEventCommand.newCorrelationId(), null, null);

    @Test
    void returnsAppendedId() {
        when(events.append(any())).thenReturn(3L);
        assertThat(recorder.recordMandatory(command)).isEqualTo(3L);
        verify(events).append(argThat(e -> e.getOutcome() == AuditOutcome.SUCCESS
                && e.getCorrelationId().equals(command.correlationId().toString())));
    }

    @Test
    void invalidCommandNeverReachesStorage() {
        assertThatIllegalArgumentException().isThrownBy(() -> recorder.recordMandatory(null));
        verifyNoInteractions(events);
    }

    @Test
    void propagatesPersistentFailure() {
        var failure = new DataIntegrityViolationException("Audit insert failed");
        when(events.append(any())).thenThrow(failure);
        assertThatThrownBy(() -> recorder.recordMandatory(command)).isSameAs(failure);
    }
}
