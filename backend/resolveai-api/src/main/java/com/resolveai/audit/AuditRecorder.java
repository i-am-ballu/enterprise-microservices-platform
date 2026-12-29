package com.resolveai.audit;

public interface AuditRecorder {
    /** Append a successful operation in the caller's writable transaction. */
    Long recordMandatory(AuditEventCommand command);
}
