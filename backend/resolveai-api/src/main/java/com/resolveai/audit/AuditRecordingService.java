package com.resolveai.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
class AuditRecordingService implements AuditRecorder {
    private final AuditEventRepository events;

    AuditRecordingService(AuditEventRepository events) {
        this.events = events;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Long recordMandatory(AuditEventCommand command) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Mandatory auditing requires a writable transaction");
        }
        return events.append(new AuditEvent(command));
    }
}
