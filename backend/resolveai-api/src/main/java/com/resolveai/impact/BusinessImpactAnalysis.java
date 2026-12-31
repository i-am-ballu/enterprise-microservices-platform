package com.resolveai.impact;

import com.resolveai.procurement.assessment.ImpactSources;
import com.resolveai.procurement.assessment.ImpactSources.Issue;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;

import static com.resolveai.impact.ImpactAssessment.*;
import static com.resolveai.impact.ImpactAssessment.Reason.*;
import static com.resolveai.impact.ImpactAssessment.Status.*;

@Component
public class BusinessImpactAnalysis {
    // Scenario guard only. V14 supplies no operational freshness contract.
    static final Duration DEMO_MAX_AGE = Duration.ofHours(24);

    public ImpactAssessment evaluate(long incident, long caseId, List<Long> evidence, Line line,
                                     Reliability reliability, List<Document> documents,
                                     List<String> receiptReasons, ImpactSources sources,
                                     Optional<BigDecimal> outstanding, boolean partialDelivery) {
        if (sources.line() != line.lineId() || sources.product() != line.productId()
                || !sources.unit().equals(line.unit())) throw new IllegalArgumentException("Different source scopes");
        var reasons = EnumSet.of(INBOUND_COMPLETENESS_UNKNOWN, ALLOCATION_UNVERIFIED, STOCK_FRESHNESS_UNVERIFIED);
        if (!sources.issues().isEmpty()) reasons.add(SOURCE_CONFLICT);
        if (reliability == Reliability.REVIEW_REQUIRED) reasons.add(RECEIPT_REVIEW);
        if (line.received().isEmpty()) reasons.add(RECEIPT_UNKNOWN);
        if (!line.claims().issues().isEmpty()) reasons.add(CLAIM_CONFLICT);
        if (!line.commitments().issues().isEmpty()) reasons.add(COMMITMENT_CONFLICT);
        var now = sources.evaluatedAt();
        var demand = sources.demands().stream().filter(d -> d.line() == sources.line()).toList();
        if (demand.isEmpty()) reasons.add(MISSING_REQUIREMENT);
        if (demand.size() > 1) reasons.add(MULTIPLE_REQUIREMENTS);
        for (var d : demand) {
            if (d.due().isBefore(now)) reasons.add(DEADLINE_PASSED);
            if (sources.demands().stream().anyMatch(other ->
                    other.line() != sources.line() && !other.due().isAfter(d.due()))) reasons.add(COMPETING_DEMAND);
        }
        for (var d : sources.demands()) {
            if (!line.unit().equals(d.unit())) reasons.add(UNIT_MISMATCH);
            if (d.recorded().isAfter(now)) reasons.add(INCONSISTENT_TIMESTAMP);
        }
        var stock = sources.balances();
        if (stock.isEmpty()) reasons.add(MISSING_STOCK);
        if (stock.size() > 1) reasons.add(TIED_STOCK);
        for (var s : stock) {
            if (!s.unit().equals(line.unit())) reasons.add(UNIT_MISMATCH);
            if (s.recorded().isAfter(now) || s.effective().isAfter(s.recorded())) reasons.add(INCONSISTENT_TIMESTAMP);
            if (s.effective().isBefore(now.minus(DEMO_MAX_AGE))) reasons.add(STALE_FOR_SIMULATION);
            if (sources.latestReceiptRecord().filter(r -> !s.effective().isAfter(r)).isPresent()) {
                reasons.add(STOCK_PREDATES_RECEIPT);
            }
            if (s.usable().compareTo(stock.getFirst().usable()) != 0) reasons.add(CONFLICTING_STOCK);
        }
        if (sources.invoices().isEmpty()) reasons.add(MISSING_INVOICE);
        if (sources.invoices().size() > 1) reasons.add(MULTIPLE_INVOICE_LINES);
        var invoice = sources.invoices().size() == 1 ? Optional.of(sources.invoices().getFirst().quantity())
                : Optional.<BigDecimal>empty();
        boolean review = !Collections.disjoint(reasons, EnumSet.of(SOURCE_CONFLICT, RECEIPT_REVIEW,
                CLAIM_CONFLICT, COMMITMENT_CONFLICT, MULTIPLE_REQUIREMENTS, COMPETING_DEMAND,
                CONFLICTING_STOCK, UNIT_MISMATCH, INCONSISTENT_TIMESTAMP));
        Optional<Simulation> simulation = Optional.empty();
        if (sources.simulated() && !review && reliability == Reliability.DETERMINATE && line.received().isPresent()
                && stock.size() == 1 && demand.size() == 1 && !reasons.contains(DEADLINE_PASSED)
                && !reasons.contains(STOCK_PREDATES_RECEIPT) && !reasons.contains(STALE_FOR_SIMULATION)) {
            var required = demand.getFirst();
            var balance = stock.getFirst();
            var result = SupplyCalculation.project(sources.product(), required, balance, SupplyCalculation.AssumedInbound.zero());
            simulation = Optional.of(new Simulation(result.status(), result.available(), result.shortage(),
                    List.of(Assumption.SNAPSHOT_STILL_USABLE, Assumption.NO_OTHER_USABLE_INBOUND_BY_DEADLINE,
                            Assumption.NO_COMPETING_ALLOCATION)));
        }
        // A current snapshot cannot reconstruct quantities before a future-dated record.
        if (sources.issues().contains(Issue.FUTURE_RECEIPT)) {
            line = new Line(line.lineId(), line.productId(), line.unit(), line.ordered(), Optional.empty(),
                    List.of(), line.claims(), line.commitments());
            reasons.add(RECEIPT_UNKNOWN);
            outstanding = Optional.empty();
        }
        if (sources.issues().contains(Issue.FUTURE_CLAIM)) {
            var unavailable = new History(List.of(), List.of(), Optional.empty());
            line = new Line(line.lineId(), line.productId(), line.unit(), line.ordered(), line.received(),
                    line.contributors(), unavailable, unavailable);
        }
        return new ImpactAssessment(incident, caseId, evidence, line, documents, receiptReasons, sources,
                outstanding, partialDelivery && !sources.issues().contains(Issue.FUTURE_RECEIPT)
                        && !sources.issues().contains(Issue.FUTURE_CLAIM),
                invoice, review ? REVIEW_REQUIRED : UNKNOWN, List.copyOf(reasons), simulation);
    }
}
