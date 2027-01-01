package com.resolveai.investigation;

import com.resolveai.impact.ImpactAssessment;
import com.resolveai.impact.ImpactAssessment.Reason;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.History;

import java.math.BigDecimal;
import java.util.*;

import static com.resolveai.investigation.Investigation.*;
import static com.resolveai.investigation.Investigation.Kind.*;
import static com.resolveai.investigation.Investigation.Source.*;

/** Per-call projection of a single authorized assessment. No lookups or quantity calculations. */
final class InvestigationFindings {
    private final List<Finding> findings = new ArrayList<>();

    List<Finding> describe(ImpactAssessment a) {
        var s = a.sources();
        var line = a.position();
        var scope = new Reference(PO_LINE, s.line());
        var product = new Reference(PRODUCT, s.product());
        var origin = new ArrayList<>(List.of(scope, new Reference(INCIDENT, a.incidentId()),
                new Reference(BUSINESS_CASE, a.caseId())));
        a.evidenceIds().forEach(id -> origin.add(new Reference(EVIDENCE_REFERENCE, id)));
        note(CONFIRMED_FACT, "INCIDENT_RECORDED", "An audited partial-delivery incident was opened. Its links preserve historical scope.", origin);
        amount(CONFIRMED_FACT, "ORDERED", "Quantity ordered on this line.", line.ordered(), line.unit(), List.of(scope));

        var receipts = new ArrayList<>(List.of(scope));
        var context = new ArrayList<>(List.of(scope, product));
        var receiptReasons = new ArrayList<>(a.receiptReasons());
        for (var doc : a.documents()) {
            var refs = new ArrayList<>(List.of(new Reference(GRN, doc.grnId())));
            doc.reviews().forEach(id -> refs.add(new Reference(WAREHOUSE_REVIEW, id)));
            context.addAll(refs);
            receiptReasons.addAll(doc.reasons());
            if (!Collections.disjoint(doc.receiptLines(), line.contributors())) receipts.addAll(refs);
        }
        line.contributors().forEach(id -> receipts.add(new Reference(RECEIPT_LINE, id)));
        context.addAll(receipts);
        line.received().ifPresent(q -> amount(CONFIRMED_FACT, "ELIGIBLE_RECEIVED",
                "Current eligible receipts do not establish usable inventory.", q, line.unit(), receipts));
        line.claims().effective().ifPresent(c -> amount(CONFIRMED_FACT, "RECORDED_CLAIM",
                "The supplier claimed this quantity. The claim alone cannot prove physical delivery.",
                c.quantity(), line.unit(), List.of(scope, new Reference(SUPPLIER_CONFIRMATION, c.id()))));
        if (line.claims().effective().isEmpty() && line.claims().issues().isEmpty()) {
            note(INSUFFICIENT_EVIDENCE, "CLAIM_UNAVAILABLE", "No usable current delivery claim.", List.of(scope));
        }
        if (line.received().isPresent()) {
            a.missing().ifPresent(q -> {
                if (q.signum() == 0) {
                    amount(CONFIRMED_FACT, "NO_CURRENT_GAP", "No ordered quantity remains outstanding. Incident status is independent.",
                            q, line.unit(), receipts);
                } else if (a.partialDelivery() && line.claims().effective().isPresent()) {
                    var refs = new ArrayList<>(receipts);
                    refs.add(new Reference(SUPPLIER_CONFIRMATION, line.claims().effective().orElseThrow().id()));
                    amount(DISCREPANCY, "PARTIAL_DELIVERY", "The supported delivery discrepancy concerns the current PO line only.",
                            q, line.unit(), refs);
                } else {
                    amount(CONFIRMED_FACT, "OUTSTANDING", "Outstanding quantity alone does not prove a delivery failure.",
                            q, line.unit(), receipts);
                }
            });
        }

        var demand = new ArrayList<>(List.of(scope, product));
        for (var d : s.demands()) {
            var ref = new Reference(PRODUCTION_REQUIREMENT, d.id());
            demand.add(ref);
            if (d.line() == s.line()) amount(CONFIRMED_FACT, "RECORDED_DEMAND",
                    "Individual recorded production requirement before allocation.", d.required(), d.unit(), List.of(scope, ref));
        }
        var stock = new ArrayList<>(List.of(product));
        for (var b : s.balances()) {
            var ref = new Reference(INVENTORY_SNAPSHOT, b.id());
            stock.add(ref);
            amount(CONFIRMED_FACT, "RECORDED_BALANCE", "Observed product balance. Earlier receipts must not be added again.",
                    b.usable(), b.unit(), List.of(product, ref));
        }
        var invoices = new ArrayList<>(List.of(scope));
        for (var i : s.invoices()) {
            var ref = new Reference(INVOICE_LINE, i.invoiceLine());
            invoices.add(ref);
            amount(CONFIRMED_FACT, "INVOICE_REQUEST", "Recorded invoice line conveys no delivery proof or payment authority.",
                    i.quantity(), line.unit(), List.of(scope, ref));
        }
        var supply = new ArrayList<>(demand);
        supply.addAll(stock);
        var all = new ArrayList<>(context);
        all.addAll(supply);
        all.addAll(invoices);
        all.addAll(statements(scope, line.claims()));
        all.addAll(statements(scope, line.commitments()));
        for (var reason : new TreeSet<>(a.reasons())) {
            switch (reason) {
                case CLAIM_CONFLICT -> conflict(reason, line.claims(), scope);
                case COMMITMENT_CONFLICT -> conflict(reason, line.commitments(), scope);
                case RECEIPT_REVIEW, RECEIPT_UNKNOWN -> findings.add(new Finding(
                        reason == Reason.RECEIPT_REVIEW ? MANUAL_REVIEW_REQUIRED : INSUFFICIENT_EVIDENCE,
                        reason.name(), "Receipt evidence needs clarification before reliance.",
                        Optional.empty(), context, receiptReasons));
                case SOURCE_CONFLICT -> findings.add(new Finding(EVIDENCE_CONFLICT, reason.name(),
                        "Source scope or timing is inconsistent.", Optional.empty(), all,
                        s.issues().stream().map(Enum::name).toList()));
                case INBOUND_COMPLETENESS_UNKNOWN -> note(INSUFFICIENT_EVIDENCE, reason.name(),
                        "Complete additional usable inbound is unknown. Missing records cannot establish zero.", supply);
                case ALLOCATION_UNVERIFIED -> note(INSUFFICIENT_EVIDENCE, reason.name(), "Allocation to this demand is unverified.", supply);
                case STOCK_FRESHNESS_UNVERIFIED -> note(INSUFFICIENT_EVIDENCE, reason.name(), "Operational stock freshness is unverified.", stock);
                case MISSING_STOCK -> note(INSUFFICIENT_EVIDENCE, reason.name(), "No eligible inventory observation.", stock);
                case MISSING_REQUIREMENT -> note(INSUFFICIENT_EVIDENCE, reason.name(), "No target production requirement.", demand);
                case MISSING_INVOICE -> note(INSUFFICIENT_EVIDENCE, reason.name(), "No eligible invoice line.", invoices);
                case MULTIPLE_INVOICE_LINES -> note(MANUAL_REVIEW_REQUIRED, reason.name(), "Invoice lines cannot be combined safely.", invoices);
                case MULTIPLE_REQUIREMENTS, COMPETING_DEMAND -> note(MANUAL_REVIEW_REQUIRED, reason.name(),
                        "Demand requires allocation or revision clarification.", demand);
                case DEADLINE_PASSED -> note(INSUFFICIENT_EVIDENCE, reason.name(), "Historical coverage cannot be reconstructed.", demand);
                case CONFLICTING_STOCK -> note(EVIDENCE_CONFLICT, reason.name(), "Inventory observations disagree.", stock);
                case TIED_STOCK -> note(MANUAL_REVIEW_REQUIRED, reason.name(), "Multiple latest observations share a timestamp.", stock);
                case STALE_FOR_SIMULATION -> note(INSUFFICIENT_EVIDENCE, reason.name(), "Stock exceeds the simulation age limit.", stock);
                case STOCK_PREDATES_RECEIPT -> note(INSUFFICIENT_EVIDENCE, reason.name(), "A later independent balance is needed.", all);
                case UNIT_MISMATCH, INCONSISTENT_TIMESTAMP -> note(EVIDENCE_CONFLICT, reason.name(),
                        "Supply and demand cannot be reliably aligned.", supply);
            }
        }
        a.simulation().ifPresent(sim -> findings.add(new Finding(CONDITIONAL_ASSUMPTION,
                "SIMULATED_" + sim.status(), "Illustrative shortage under the listed assumptions only. Operational coverage remains unknown.",
                Optional.of(new Quantity(sim.potentialShortage(), line.unit())), supply,
                sim.assumptions().stream().map(Enum::name).toList())));
        note(INSUFFICIENT_EVIDENCE, "CAUSE_UNCONFIRMED", "The evidence does not establish root cause or supplier responsibility.", origin);
        return findings;
    }

    private List<Reference> statements(Reference scope, History history) {
        var refs = new ArrayList<>(List.of(scope));
        history.statements().forEach(c -> refs.add(new Reference(SUPPLIER_CONFIRMATION, c.id())));
        return refs;
    }

    private void conflict(Reason reason, History history, Reference scope) {
        findings.add(new Finding(EVIDENCE_CONFLICT, reason.name(), "Supplier history cannot support a single effective statement.",
                Optional.empty(), statements(scope, history), history.issues().stream().map(Enum::name).toList()));
    }

    private void note(Kind kind, String code, String text, List<Reference> refs) {
        findings.add(new Finding(kind, code, text, Optional.empty(), refs, List.of()));
    }

    private void amount(Kind kind, String code, String text, BigDecimal quantity, String unit, List<Reference> refs) {
        findings.add(new Finding(kind, code, text, Optional.of(new Quantity(quantity, unit)), refs, List.of()));
    }
}
