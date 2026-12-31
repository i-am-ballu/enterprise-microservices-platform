package com.resolveai.impact;

import com.resolveai.procurement.assessment.ImpactSources;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.Document;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.Line;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** Current evidence and a separately labelled simulation. No operational shortage quantity in V14. */
public record ImpactAssessment(long incidentId, long caseId, List<Long> evidenceIds,
                               Line position, List<Document> documents, List<String> receiptReasons,
                               ImpactSources sources, Optional<BigDecimal> missing, boolean partialDelivery,
                               Optional<BigDecimal> invoiceQuantity, Status status,
                               List<Reason> reasons, Optional<Simulation> simulation) {
    public ImpactAssessment {
        evidenceIds = List.copyOf(evidenceIds);
        documents = List.copyOf(documents);
        receiptReasons = List.copyOf(receiptReasons);
        reasons = List.copyOf(reasons);
    }

    public enum Status { SHORTAGE_IDENTIFIED, NO_SHORTAGE, UNKNOWN, REVIEW_REQUIRED }
    public enum Reason {
        SOURCE_CONFLICT, RECEIPT_REVIEW, RECEIPT_UNKNOWN, CLAIM_CONFLICT, COMMITMENT_CONFLICT,
        MISSING_REQUIREMENT, MULTIPLE_REQUIREMENTS, DEADLINE_PASSED, COMPETING_DEMAND,
        MISSING_STOCK, TIED_STOCK, CONFLICTING_STOCK, UNIT_MISMATCH, STOCK_PREDATES_RECEIPT,
        STALE_FOR_SIMULATION, INCONSISTENT_TIMESTAMP, MULTIPLE_INVOICE_LINES, MISSING_INVOICE,
        INBOUND_COMPLETENESS_UNKNOWN, ALLOCATION_UNVERIFIED, STOCK_FRESHNESS_UNVERIFIED
    }
    public enum Assumption {
        SNAPSHOT_STILL_USABLE, NO_OTHER_USABLE_INBOUND_BY_DEADLINE, NO_COMPETING_ALLOCATION
    }
    public record Simulation(Status status, BigDecimal available, BigDecimal potentialShortage,
                             List<Assumption> assumptions) {
        public Simulation { assumptions = List.copyOf(assumptions); }
    }
}
