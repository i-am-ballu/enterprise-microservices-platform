package com.resolveai.audit;

import java.util.UUID;

/**
 * Internal input only. The transaction owner supplies authenticated provenance,
 * verified targets and simulation context. Validation runs inside the recorder proxy.
 */
public record AuditEventCommand(Long businessCaseId, AuditActorType actorType, Long actorUserId,
                                AuditAction action, Long entityId, UUID correlationId,
                                Source source, Detail detail) {
    public record Source(AuditEntityType type, Long id) {}

    // No free-form payloads, external URLs or exception strings.
    public enum Detail {
        PARTIAL_DELIVERY, COMPLETE_DELIVERY, RECEIPT_CORRECTION, DUPLICATE_RECEIPT
    }

    public static UUID newCorrelationId() {
        return UUID.randomUUID();
    }
}
