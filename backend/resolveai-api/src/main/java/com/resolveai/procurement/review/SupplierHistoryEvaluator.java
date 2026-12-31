package com.resolveai.procurement.review;

import com.resolveai.procurement.entity.SupplierConfirmationType;
import com.resolveai.procurement.review.SupplierConfirmationHistoryReader.Row;

import java.util.*;

import static com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import static com.resolveai.procurement.assessment.ProcurementDiscrepancySource.Issue.*;

final class SupplierHistoryEvaluator {
    private record Key(long line, SupplierConfirmationType type) {}
    private final Map<Key, List<Row>> groups = new HashMap<>();
    private final Set<Key> brokenLinks = new HashSet<>();

    SupplierHistoryEvaluator(List<Row> rows) {
        Map<Long, Key> owners = new HashMap<>();
        for (var row : rows) {
            var key = new Key(row.line(), row.type());
            if (owners.put(row.value().id(), key) != null) {
                throw new IllegalStateException("Duplicate confirmation identity");
            }
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
        }
        for (var row : rows) {
            var parent = owners.get(row.value().predecessor());
            var child = owners.get(row.value().id());
            if (parent != null && !parent.equals(child)) {
                brokenLinks.add(parent);
                brokenLinks.add(child);
            }
        }
    }

    History evaluate(long line, SupplierConfirmationType type) {
        var key = new Key(line, type);
        var rows = groups.getOrDefault(key, List.of());
        var issues = EnumSet.noneOf(Issue.class);
        if (brokenLinks.contains(key)) issues.add(INVALID_HISTORY);
        Map<Long, Row> byId = new HashMap<>();
        for (var row : rows) byId.put(row.value().id(), row);
        Set<Long> superseded = new HashSet<>();
        for (var row : rows) {
            if (!row.validContext()) issues.add(INVALID_CONTEXT);
            var value = row.value();
            if (value.predecessor() == null) continue;
            var prior = byId.get(value.predecessor());
            // Strict increase across every edge excludes cycles without recursion.
            if (prior == null || !prior.reference().equals(row.reference())
                    || prior.value().revision() >= value.revision()) {
                issues.add(INVALID_HISTORY);
            }
            if (!superseded.add(value.predecessor())) issues.add(COMPETING_SUCCESSORS);
        }
        var history = rows.stream().map(Row::value)
                .sorted(Comparator.comparingInt(Statement::revision).thenComparingLong(Statement::id)).toList();
        var leaves = history.stream().filter(s -> !superseded.contains(s.id())).toList();
        if (leaves.size() > 1) issues.add(MULTIPLE_STATEMENTS);
        return new History(history, List.copyOf(issues),
                issues.isEmpty() ? leaves.stream().findFirst() : Optional.empty());
    }
}
