package com.resolveai.incident.detection;

import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

record ProcurementDiscrepancyAssessment(long orderId, boolean simulated, Instant evaluatedAt,
                                       Reliability receiptStatus, List<String> receiptReasons,
                                       List<Document> documents, List<Result> lines) {
    ProcurementDiscrepancyAssessment {
        receiptReasons = List.copyOf(receiptReasons);
        documents = List.copyOf(documents);
        lines = List.copyOf(lines);
    }

    enum Position { FULLY_RECEIVED, PARTIALLY_RECEIVED, NO_ELIGIBLE_RECEIPT, OVER_RECEIVED, UNDETERMINED }
    enum Comparison {
        NO_APPLICABLE_CLAIM, CLAIM_MATCHES_RECEIPT, CLAIM_EXCEEDS_RECEIPT, CLAIM_BELOW_RECEIPT,
        AMBIGUOUS_CLAIMS, INSUFFICIENT_RECEIPT_EVIDENCE
    }
    enum Timing {
        NO_APPLICABLE_COMMITMENT, COMMITMENT_PENDING, COMMITMENT_DUE, COMMITMENT_ELAPSED, AMBIGUOUS_COMMITMENTS
    }
    enum Finding { PARTIAL_DELIVERY, POTENTIAL_DELAY }

    record Result(Line source, Position position, Optional<BigDecimal> outstanding, Optional<BigDecimal> excess,
                  Comparison comparison, Optional<BigDecimal> claimMinusReceived, Timing timing, List<Finding> findings) {
        Result {
            findings = List.copyOf(findings);
        }
    }
}
