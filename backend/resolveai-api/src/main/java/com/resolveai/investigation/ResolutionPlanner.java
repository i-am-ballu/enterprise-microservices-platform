package com.resolveai.investigation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Stateless advisory rules. Finding codes link to the same investigation, never another read. */
public final class ResolutionPlanner {
    private ResolutionPlanner() {}

    public enum Action {
        RECONCILE_SOURCES, REVIEW_RECEIPTS, CHECK_SUPPLIER_HISTORY, PREPARE_CLARIFICATION,
        VERIFY_DELIVERY, CHECK_OPEN_BALANCE, REFRESH_STOCK, CHECK_DEMAND, VERIFY_COVERAGE,
        LOCATE_INVOICE, REQUEST_FINANCE_REVIEW
    }

    public record Step(Action action, String title, String rationale, List<String> basis) {
        public Step {
            basis = List.copyOf(basis);
            if (basis.isEmpty()) throw new IllegalArgumentException("Missing plan evidence");
        }
    }

    public static List<Step> recommend(Investigation investigation) {
        var codes = investigation.findings().stream().map(Investigation.Finding::code).collect(Collectors.toSet());
        if (!codes.contains("INCIDENT_RECORDED")) return List.of();
        var plan = new Rules(codes);
        if (plan.add(Action.RECONCILE_SOURCES, "Reconcile source records",
                "Scope or timing conflicts prevent reliance on this snapshot. Check the original records first.",
                "SOURCE_CONFLICT")) return List.copyOf(plan.steps);

        boolean receipts = plan.add(Action.REVIEW_RECEIPTS, "Request warehouse evidence review",
                "Eligible delivery cannot be established reliably. Check receipt links and review decisions.",
                "RECEIPT_UNKNOWN", "RECEIPT_REVIEW");
        boolean supplier = plan.add(Action.CHECK_SUPPLIER_HISTORY, "Check supplier statements",
                "A missing or disputed statement needs clarification before relying on a supplier account.",
                "CLAIM_CONFLICT", "COMMITMENT_CONFLICT", "CLAIM_UNAVAILABLE");
        if (!receipts && codes.contains("ELIGIBLE_RECEIVED")) {
            if (codes.contains("NO_CURRENT_GAP")) {
                plan.add(Action.VERIFY_DELIVERY, "Verify delivery against the order",
                        "No ordered quantity remains outstanding. Check the receipts and historical evidence before any closure decision.",
                        "NO_CURRENT_GAP", "ELIGIBLE_RECEIVED", "INCIDENT_RECORDED");
            } else if (!supplier && codes.contains("RECORDED_CLAIM") && codes.contains("PARTIAL_DELIVERY")) {
                plan.add(Action.PREPARE_CLARIFICATION, "Prepare a supplier clarification for review",
                        "The delivery claim and eligible receipts differ. Ask for dispatch evidence and the expected balance date without assigning fault.",
                        "PARTIAL_DELIVERY", "RECORDED_CLAIM", "ELIGIBLE_RECEIVED");
            }
            plan.add(Action.CHECK_OPEN_BALANCE, "Check remaining delivery terms",
                    "An outstanding balance alone does not establish a delivery failure.", "OUTSTANDING");
        }
        plan.add(Action.REFRESH_STOCK, "Obtain an independent inventory count",
                "The available stock evidence is missing, disputed or outdated. Do not add receipts to an inclusive balance.",
                "MISSING_STOCK", "CONFLICTING_STOCK", "TIED_STOCK", "STALE_FOR_SIMULATION", "STOCK_PREDATES_RECEIPT");
        plan.add(Action.CHECK_DEMAND, "Reconcile production requirements",
                "Confirm the applicable demand, allocation, units and deadline before estimating coverage.",
                "MISSING_REQUIREMENT", "MULTIPLE_REQUIREMENTS", "COMPETING_DEMAND", "DEADLINE_PASSED",
                "UNIT_MISMATCH", "INCONSISTENT_TIMESTAMP");
        plan.add(Action.VERIFY_COVERAGE, "Verify usable supply and allocation",
                "Check stock freshness, other inbound supply by the deadline and competing allocations. A simulation cannot confirm operational coverage.",
                "INBOUND_COMPLETENESS_UNKNOWN", "ALLOCATION_UNVERIFIED", "STOCK_FRESHNESS_UNVERIFIED",
                "SIMULATED_SHORTAGE_IDENTIFIED", "SIMULATED_NO_SHORTAGE");
        if (!plan.add(Action.LOCATE_INVOICE, "Locate the invoice evidence",
                "No eligible invoice line is available for comparison.", "MISSING_INVOICE")) {
            plan.add(Action.REQUEST_FINANCE_REVIEW, "Refer invoice evidence to Finance for review",
                    "Billed quantities require independent reconciliation. Delivery evidence alone cannot authorize payment.",
                    "INVOICE_REQUEST", "MULTIPLE_INVOICE_LINES");
        }
        return List.copyOf(plan.steps);
    }

    private static final class Rules {
        private final Set<String> codes;
        private final List<Step> steps = new ArrayList<>();

        Rules(Set<String> codes) {
            this.codes = codes;
        }

        boolean add(Action action, String title, String rationale, String... triggers) {
            var basis = List.of(triggers).stream().filter(codes::contains).toList();
            if (basis.isEmpty()) return false;
            steps.add(new Step(action, title, rationale, basis));
            return true;
        }
    }
}
