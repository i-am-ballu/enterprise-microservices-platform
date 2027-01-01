package com.resolveai.investigation;

import com.resolveai.impact.ImpactAssessment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Internal advisory view. Quantities belong to the cited observation and its own unit. */
public record Investigation(long incidentId, long caseId, long orderId, long lineId, long productId,
                            boolean simulated, Instant evaluatedAt, ImpactAssessment.Status operationalStatus,
                            List<Finding> findings) {
    public Investigation {
        findings = List.copyOf(findings);
    }

    public enum Kind {
        CONFIRMED_FACT, DISCREPANCY, EVIDENCE_CONFLICT, INSUFFICIENT_EVIDENCE,
        CONDITIONAL_ASSUMPTION, MANUAL_REVIEW_REQUIRED
    }

    public enum Source {
        INCIDENT, BUSINESS_CASE, EVIDENCE_REFERENCE, PO_LINE, PRODUCT, SUPPLIER_CONFIRMATION,
        GRN, RECEIPT_LINE, WAREHOUSE_REVIEW, INVOICE_LINE, INVENTORY_SNAPSHOT, PRODUCTION_REQUIREMENT
    }

    public record Reference(Source type, long id) {
        public Reference {
            if (id <= 0) throw new IllegalArgumentException("Invalid source identity");
        }
    }

    public record Quantity(BigDecimal value, String unit) {}

    public record Finding(Kind kind, String code, String explanation, Optional<Quantity> quantity,
                          List<Reference> references, List<String> reasons) {
        public Finding {
            references = references.stream().distinct().sorted(java.util.Comparator
                    .comparing(Reference::type).thenComparingLong(Reference::id)).toList();
            if (references.isEmpty()) throw new IllegalArgumentException("Unattributed finding");
            reasons = reasons.stream().distinct().sorted().toList();
        }
    }

    public static Investigation explain(ImpactAssessment assessment) {
        var sources = assessment.sources();
        return new Investigation(assessment.incidentId(), assessment.caseId(), sources.order(), sources.line(),
                sources.product(), sources.simulated(), sources.evaluatedAt(), assessment.status(),
                new InvestigationFindings().describe(assessment));
    }
}
