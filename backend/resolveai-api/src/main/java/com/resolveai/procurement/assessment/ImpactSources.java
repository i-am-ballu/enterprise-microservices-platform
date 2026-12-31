package com.resolveai.procurement.assessment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Persisted observations, including ties. No inference of completeness from an empty query. */
public record ImpactSources(long order, long line, long product, String unit, boolean simulated,
                            Instant evaluatedAt, List<Balance> balances, List<Demand> demands,
                            List<Invoice> invoices, Optional<Instant> latestReceiptRecord,
                            List<Issue> issues) {
    public ImpactSources {
        balances = balances.stream().sorted(Comparator.comparing(Balance::effective).thenComparingLong(Balance::id)).toList();
        demands = demands.stream().sorted(Comparator.comparing(Demand::due).thenComparingLong(Demand::id)).toList();
        invoices = invoices.stream().sorted(Comparator.comparingLong(Invoice::invoiceLine)).toList();
        issues = issues.stream().sorted(Comparator.naturalOrder()).toList();
    }

    public record Balance(long id, BigDecimal usable, String unit, Instant effective, Instant recorded) {}
    public record Demand(long id, long line, BigDecimal required, String unit, Instant due, Instant recorded) {}
    public record Invoice(long id, long invoiceLine, BigDecimal quantity, Instant recorded) {}

    public enum Issue { INCONSISTENT_CONTEXT, PRODUCT_UNIT_CHANGED, FUTURE_RECEIPT, FUTURE_CLAIM }
}
