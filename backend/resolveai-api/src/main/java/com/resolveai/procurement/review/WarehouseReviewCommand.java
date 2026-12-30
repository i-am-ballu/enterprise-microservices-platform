package com.resolveai.procurement.review;

import java.util.UUID;

record WarehouseReviewCommand(long grnId, Long relatedGrnId, Long evidenceReferenceId,
                              int expectedRevision, WarehouseReviewOutcome outcome,
                              WarehouseReviewReason reason, String requestId) {
    WarehouseReviewCommand {
        if (grnId <= 0 || (relatedGrnId != null && (relatedGrnId <= 0 || relatedGrnId == grnId))
                || (evidenceReferenceId != null && evidenceReferenceId <= 0)
                || expectedRevision < 0 || expectedRevision == Integer.MAX_VALUE || outcome == null) {
            throw new IllegalArgumentException("Invalid review scope or revision");
        }
        if (requestId == null || requestId.length() != 36 || !UUID.fromString(requestId).toString().equals(requestId)
                || requestId.equals("00000000-0000-0000-0000-000000000000")) {
            throw new IllegalArgumentException("Canonical non-nil request UUID required");
        }
        outcome.validate(reason, relatedGrnId);
    }
}
