package com.resolveai.impact;

import com.resolveai.procurement.assessment.ImpactSources.Balance;
import com.resolveai.procurement.assessment.ImpactSources.Demand;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static com.resolveai.impact.ImpactAssessment.Status;

/** Hypothetical, single-product, unallocated supply only. No caller-facing inbound assertion. */
final class SupplyCalculation {
    record Arrival(long id, long product, long line, BigDecimal quantity, String unit, Instant usableAt) {}
    record AssumedInbound(List<Arrival> arrivals) {
        AssumedInbound {
            arrivals = List.copyOf(arrivals);
            if (arrivals.stream().map(Arrival::id).distinct().count() != arrivals.size()) {
                throw new IllegalArgumentException("Overlapping inbound evidence");
            }
        }
        static AssumedInbound zero() { return new AssumedInbound(List.of()); }
    }
    record Projection(Status status, BigDecimal available, BigDecimal shortage) {}

    static Projection project(long product, Demand demand, Balance balance, AssumedInbound supply) {
        if (!demand.unit().equals(balance.unit()) || demand.due().isBefore(balance.effective())
                || demand.required().signum() <= 0 || balance.usable().signum() < 0) {
            throw new IllegalArgumentException("Incompatible demand or balance");
        }
        BigDecimal available = balance.usable();
        for (var incoming : supply.arrivals()) {
            if (incoming.product() != product || incoming.line() != demand.line()
                    || incoming.id() <= 0 || incoming.quantity().signum() <= 0 || !incoming.unit().equals(demand.unit())
                    || !incoming.usableAt().isAfter(balance.effective())) {
                throw new IllegalArgumentException("Unscoped or potentially reflected inbound");
            }
            if (!incoming.usableAt().isAfter(demand.due())) available = available.add(incoming.quantity());
        }
        var shortage = demand.required().subtract(available).max(BigDecimal.ZERO);
        return new Projection(shortage.signum() > 0 ? Status.SHORTAGE_IDENTIFIED : Status.NO_SHORTAGE,
                available, shortage);
    }
}
