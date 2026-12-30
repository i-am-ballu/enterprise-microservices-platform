package com.resolveai.procurement.review;

import java.util.Set;

import static com.resolveai.procurement.review.WarehouseReviewReason.*;

enum WarehouseReviewOutcome {
    CONFIRMED_RECEIPT(RECEIPT_VERIFIED),
    CONFIRMED_DUPLICATE(DUPLICATE_DOCUMENT),
    CONFIRMED_REPLACEMENT(CORRECTION_VERIFIED),
    REJECTED_CORRECTION(CORRECTION_REJECTED),
    UNRESOLVED(CONFLICTING_RECEIPT_DETAILS, AMBIGUOUS_RECEIPT_LINES),
    INSUFFICIENT_EVIDENCE(MISSING_REQUIRED_EVIDENCE);

    private final Set<WarehouseReviewReason> reasons;

    WarehouseReviewOutcome(WarehouseReviewReason... reasons) {
        this.reasons = Set.of(reasons);
    }

    void validate(WarehouseReviewReason reason, Long related) {
        boolean scope = switch (this) {
            case CONFIRMED_RECEIPT -> related == null;
            case UNRESOLVED, INSUFFICIENT_EVIDENCE -> true;
            default -> related != null;
        };
        if (!scope || reason == null || !reasons.contains(reason)) {
            throw new IllegalArgumentException("Incompatible review reason or related receipt");
        }
    }
}
