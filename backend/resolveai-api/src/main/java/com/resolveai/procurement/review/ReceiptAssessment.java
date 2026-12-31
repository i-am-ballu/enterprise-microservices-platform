package com.resolveai.procurement.review;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Internal evidence snapshot. Only a determinate assessment has authoritative quantities. */
record ReceiptAssessment(long orderId, boolean simulated, Status status, Set<Reason> reasons,
                         List<Line> lines, List<Document> documents) {
    ReceiptAssessment {
        lines = List.copyOf(lines);
        documents = List.copyOf(documents);
        reasons = Set.copyOf(reasons);
    }

    enum Status { DETERMINATE, REVIEW_REQUIRED, INSUFFICIENT_EVIDENCE }

    enum Reason {
        NO_ORDER_LINES, NO_RECEIPT, INCOMPLETE_DOCUMENT, INCOMPLETE_LINE, MISSING_REQUIRED_EVIDENCE,
        INVALID_CONTEXT, AMBIGUOUS_RECEIPT_LINES, CONFLICTING_RECEIPT_DETAILS, INVALID_HISTORY,
        UNSUPPORTED_RELATIONSHIP, PENDING_CORRECTION, RELATED_UNCERTAINTY, SOURCE_COLLISION,
        EXCLUDED_DOCUMENT, EXCLUDED_LINE, DUPLICATE, SUPERSEDED, REJECTED_CORRECTION
    }

    record Line(long poLineId, long productId, String unit, BigDecimal ordered,
                BigDecimal confirmedSubtotal, Optional<BigDecimal> received, List<Long> contributingLineIds) {
        Line {
            contributingLineIds = List.copyOf(contributingLineIds);
        }
    }

    record Decision(long id, int revision, WarehouseReviewOutcome outcome, WarehouseReviewReason reason,
                    Long relatedId) {}

    record Document(long grnId, Long duplicateOf, Long supersedes, List<Long> receiptLineIds,
                    List<Long> excludedLineIds, List<Decision> history, Optional<Decision> effective,
                    Set<Reason> reasons) {
        Document {
            receiptLineIds = List.copyOf(receiptLineIds);
            excludedLineIds = List.copyOf(excludedLineIds);
            history = List.copyOf(history);
            reasons = Set.copyOf(reasons);
        }
    }
}
