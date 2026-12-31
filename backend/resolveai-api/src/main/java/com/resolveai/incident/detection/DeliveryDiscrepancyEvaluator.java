package com.resolveai.incident.detection;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

import static com.resolveai.incident.detection.ProcurementDiscrepancyAssessment.*;
import static com.resolveai.incident.detection.ProcurementDiscrepancyAssessment.Comparison.*;
import static com.resolveai.incident.detection.ProcurementDiscrepancyAssessment.Position.*;
import static com.resolveai.incident.detection.ProcurementDiscrepancyAssessment.Timing.*;
import static com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import static java.math.BigDecimal.ZERO;

final class DeliveryDiscrepancyEvaluator {
    static ProcurementDiscrepancyAssessment evaluate(Snapshot order, Long lineId, Instant now) {
        var results = order.lines().stream().sorted(Comparator.comparingLong(Line::lineId))
                .map(line -> {
                    if (line.received().isPresent() != (order.reliability() == Reliability.DETERMINATE)) {
                        throw new IllegalStateException("Inconsistent receipt assessment");
                    }
                    return compare(line, now);
                }).toList();
        var selected = results.stream().filter(r -> lineId == null || r.source().lineId() == lineId).toList();
        if (lineId != null && selected.isEmpty()) throw new IllegalArgumentException("Unknown order line");
        return new ProcurementDiscrepancyAssessment(order.orderId(), order.simulated(), now,
                order.reliability(), order.reasons(), order.documents(), selected);
    }

    private static Result compare(Line line, Instant now) {
        var remaining = line.received().map(line.ordered()::subtract);
        var outstanding = remaining.map(q -> q.max(ZERO));
        var excess = remaining.map(q -> q.negate().max(ZERO));
        var position = line.received().map(q -> position(q, line.ordered())).orElse(UNDETERMINED);
        var claim = line.claims().effective();
        var difference = claim.flatMap(c -> line.received().map(c.quantity()::subtract));
        Comparison comparison;
        if (!line.claims().issues().isEmpty()) comparison = AMBIGUOUS_CLAIMS;
        else if (claim.isEmpty()) comparison = NO_APPLICABLE_CLAIM;
        else comparison = difference.map(delta -> switch (delta.signum()) {
            case 1 -> CLAIM_EXCEEDS_RECEIPT;
            case -1 -> CLAIM_BELOW_RECEIPT;
            default -> CLAIM_MATCHES_RECEIPT;
        }).orElse(INSUFFICIENT_RECEIPT_EVIDENCE);

        var timing = timing(line.commitments(), now);
        var findings = EnumSet.noneOf(Finding.class);
        if (position == PARTIALLY_RECEIVED && claim.filter(c -> c.quantity().compareTo(line.ordered()) == 0).isPresent()) {
            findings.add(Finding.PARTIAL_DELIVERY);
        }
        if (timing == COMMITMENT_ELAPSED && outstanding.filter(q -> q.signum() > 0).isPresent()
                && line.received().orElseThrow().compareTo(line.commitments().effective().orElseThrow().quantity()) < 0) {
            findings.add(Finding.POTENTIAL_DELAY);
        }
        return new Result(line, position, outstanding, excess, comparison, difference, timing, List.copyOf(findings));
    }

    private static Position position(BigDecimal received, BigDecimal ordered) {
        if (received.signum() == 0) return NO_ELIGIBLE_RECEIPT;
        return switch (received.compareTo(ordered)) {
            case 1 -> OVER_RECEIVED;
            case -1 -> PARTIALLY_RECEIVED;
            default -> FULLY_RECEIVED;
        };
    }

    private static Timing timing(History history, Instant now) {
        if (!history.issues().isEmpty()) return AMBIGUOUS_COMMITMENTS;
        if (history.effective().isEmpty()) return NO_APPLICABLE_COMMITMENT;
        var promise = history.effective().orElseThrow().promisedAt();
        if (now.isBefore(promise)) return COMMITMENT_PENDING;
        return now.equals(promise) ? COMMITMENT_DUE : COMMITMENT_ELAPSED;
    }
}
