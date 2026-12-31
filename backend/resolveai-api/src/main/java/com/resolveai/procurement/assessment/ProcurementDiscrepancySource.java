package com.resolveai.procurement.assessment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ProcurementDiscrepancySource {
    Snapshot read(long orderId);

    enum Reliability { DETERMINATE, REVIEW_REQUIRED, INSUFFICIENT_EVIDENCE }
    enum Issue { INVALID_CONTEXT, INVALID_HISTORY, COMPETING_SUCCESSORS, MULTIPLE_STATEMENTS }

    record Snapshot(long orderId, boolean simulated, Reliability reliability, List<String> reasons,
                    List<Document> documents, List<Line> lines) {
        public Snapshot {
            reasons = List.copyOf(reasons);
            documents = List.copyOf(documents);
            lines = List.copyOf(lines);
        }
    }

    record Document(long grnId, List<Long> receiptLines, List<Long> reviews, List<String> reasons) {
        public Document {
            receiptLines = List.copyOf(receiptLines);
            reviews = List.copyOf(reviews);
            reasons = List.copyOf(reasons);
        }
    }

    record Line(long lineId, long productId, String unit, BigDecimal ordered,
                Optional<BigDecimal> received, List<Long> contributors, History claims, History commitments) {
        public Line {
            contributors = List.copyOf(contributors);
        }
    }

    record Statement(long id, int revision, Long predecessor, BigDecimal quantity, Instant promisedAt) {}

    record History(List<Statement> statements, List<Issue> issues, Optional<Statement> effective) {
        public History {
            statements = List.copyOf(statements);
            issues = List.copyOf(issues);
            if (!issues.isEmpty() && effective.isPresent()) {
                throw new IllegalArgumentException("Ambiguous statement cannot be effective");
            }
        }
    }
}
