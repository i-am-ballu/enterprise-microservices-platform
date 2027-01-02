package com.resolveai.audit;

public interface AuditRecorder {
    /** Append an operation outcome in the caller's writable transaction. */
    Long recordMandatory(AuditEventCommand command);
}
