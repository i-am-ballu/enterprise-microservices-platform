package com.resolveai.procurement.review;

import java.math.BigDecimal;
import java.util.*;

import static com.resolveai.procurement.review.ReceiptAssessment.*;
import static com.resolveai.procurement.review.ReceiptAssessment.Reason.*;
import static com.resolveai.procurement.review.ReceiptAssessment.Status.*;
import static com.resolveai.procurement.review.ReceiptSnapshot.*;

final class ReceiptEvaluator {
    private ReceiptEvaluator() {}

    static Status status(Reason reason) {
        return switch (reason) {
            case EXCLUDED_DOCUMENT, EXCLUDED_LINE, DUPLICATE, SUPERSEDED, REJECTED_CORRECTION -> DETERMINATE;
            case INCOMPLETE_DOCUMENT, INCOMPLETE_LINE, NO_RECEIPT, NO_ORDER_LINES,
                    MISSING_REQUIRED_EVIDENCE, RELATED_UNCERTAINTY -> INSUFFICIENT_EVIDENCE;
            default -> REVIEW_REQUIRED;
        };
    }

    static ReceiptAssessment assess(ReceiptSnapshot snapshot, Long lineId) {
        var reasons = EnumSet.noneOf(Reason.class);
        Map<Long, Item> items = new TreeMap<>();
        if (snapshot.supplier() <= 0 || snapshot.simulated() != snapshot.supplierSimulated()) {
            reasons.add(INVALID_CONTEXT);
        }
        for (var item : snapshot.items()) {
            if (items.put(item.id(), item) != null || item.product() <= 0 || item.id() <= 0
                    || item.simulated() != snapshot.simulated() || item.unit() == null || item.unit().isBlank()
                    || item.ordered() == null || item.ordered().signum() <= 0) {
                reasons.add(INVALID_CONTEXT);
            }
        }
        if (lineId != null && !items.containsKey(lineId)) {
            throw new IllegalArgumentException("Line outside order");
        }
        if (items.isEmpty()) {
            reasons.add(NO_ORDER_LINES);
        }
        boolean validContext = !reasons.contains(INVALID_CONTEXT);
        Map<Long, ReceiptDocument> docs = new TreeMap<>();
        for (var header : snapshot.headers()) {
            long id = header.source().id();
            if (id <= 0 || docs.put(id, new ReceiptDocument(header)) != null) {
                throw new IllegalStateException("Invalid receipt identity");
            }
        }
        for (var entry : snapshot.entries()) {
            requireDocument(docs, entry.grn()).entries.add(entry);
        }
        for (var review : snapshot.reviews()) {
            requireDocument(docs, review.grn()).reviews.add(review);
        }
        for (var doc : docs.values()) {
            if (!validContext) {
                doc.reasons.add(INVALID_CONTEXT);
            }
            doc.validate(snapshot, items, docs);
        }
        new ReceiptRelationships(docs).evaluate();

        // Hold the order under material document uncertainty, even for a line projection.
        Map<Long, List<Entry>> contributions = new HashMap<>();
        Set<Long> observed = new HashSet<>();
        for (var doc : docs.values()) {
            reasons.addAll(doc.reasons);
            for (var entry : doc.entries) {
                observed.add(entry.item());
                if (doc.countable() && ReceiptDocument.eligible(entry)) {
                    contributions.computeIfAbsent(entry.item(), k -> new ArrayList<>()).add(entry);
                }
            }
        }
        if (lineId != null) {
            items.keySet().retainAll(Set.of(lineId));
        }
        if (!observed.containsAll(items.keySet())) {
            reasons.add(NO_RECEIPT);
        }
        Status result = reasons.stream().anyMatch(r -> status(r) == REVIEW_REQUIRED) ? REVIEW_REQUIRED
                : reasons.stream().anyMatch(r -> status(r) == INSUFFICIENT_EVIDENCE) ? INSUFFICIENT_EVIDENCE
                : DETERMINATE;
        var lines = new ArrayList<Line>();
        for (var item : items.values()) {
            var included = contributions.getOrDefault(item.id(), List.of());
            BigDecimal subtotal = included.stream().map(Entry::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
            lines.add(new Line(item.id(), item.product(), item.unit(), item.ordered(), subtotal,
                    result == DETERMINATE ? Optional.of(subtotal) : Optional.empty(),
                    included.stream().map(Entry::id).toList()));
        }
        return new ReceiptAssessment(snapshot.order(), snapshot.simulated(), result, reasons, lines,
                docs.values().stream().map(ReceiptDocument::result).toList());
    }

    private static ReceiptDocument requireDocument(Map<Long, ReceiptDocument> docs, long id) {
        var doc = docs.get(id);
        if (doc == null) {
            throw new IllegalStateException("Incomplete or cross-order receipt graph");
        }
        return doc;
    }
}
