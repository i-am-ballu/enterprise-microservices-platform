package com.resolveai.procurement.review;

import java.util.*;

import static com.resolveai.procurement.review.ReceiptAssessment.*;
import static com.resolveai.procurement.review.ReceiptAssessment.Reason.*;
import static com.resolveai.procurement.review.ReceiptSnapshot.*;
import static com.resolveai.procurement.review.WarehouseReviewOutcome.*;

/** Mutable only during a single assessment. Never attached to the persistence context. */
final class ReceiptDocument {
    final Header header;
    final GoodsReceiptNoteView source;
    final List<Entry> entries = new ArrayList<>();
    final List<Review> reviews = new ArrayList<>();
    final Set<Reason> reasons = EnumSet.noneOf(Reason.class);
    final Set<ReceiptDocument> neighbours = new HashSet<>();
    Decision effective;

    ReceiptDocument(Header header) {
        this.header = header;
        source = header.source();
    }

    static boolean eligible(Entry line) {
        return switch (line.status()) {
            case ACCEPTED, POSTED -> true;
            default -> false;
        };
    }

    void validate(ReceiptSnapshot snapshot, Map<Long, Item> items, Map<Long, ReceiptDocument> documents) {
        if (source.supplier() != snapshot.supplier() || source.order() != snapshot.order()
                || source.simulated() != snapshot.simulated() || source.creator() <= 0) {
            reasons.add(INVALID_CONTEXT);
        }
        if (source.revision() <= 0 || source.number() == null || source.number().isBlank()
                || header.date() == null || header.recorded() == null || header.reference() == null
                || header.reference().isBlank() || entries.isEmpty()) {
            reasons.add(INCOMPLETE_DOCUMENT);
        }
        switch (source.status()) {
            case ACCEPTED, POSTED -> { }
            default -> reasons.add(EXCLUDED_DOCUMENT);
        }
        entries.sort(Comparator.comparingLong(Entry::id));
        Set<String> locators = new HashSet<>();
        Set<Long> repeated = new HashSet<>();
        Set<Long> unidentified = new HashSet<>();
        for (var line : entries) {
            if (line.id() <= 0 || !items.containsKey(line.item()) || line.order() != source.order()) {
                reasons.add(INVALID_CONTEXT);
            }
            if (!eligible(line)) {
                reasons.add(EXCLUDED_LINE);
            }
            if (line.quantity() == null || line.quantity().signum() < 0
                    || (eligible(line) && line.quantity().signum() == 0)) {
                reasons.add(INCOMPLETE_LINE);
            }
            boolean missing = line.locator() == null || line.locator().isBlank();
            if ((!missing && !locators.add(line.locator().strip()))
                    || (!repeated.add(line.item()) && (missing || unidentified.contains(line.item())))) {
                reasons.add(AMBIGUOUS_RECEIPT_LINES);
            }
            if (missing) {
                unidentified.add(line.item());
            }
        }
        validateHistory(documents);
    }

    private void validateHistory(Map<Long, ReceiptDocument> documents) {
        reviews.sort(Comparator.comparingInt(r -> r.decision().revision()));
        Long canonical = null;
        int revision = 0;
        for (var review : reviews) {
            var d = review.decision();
            var target = d.relatedId() == null ? null : documents.get(d.relatedId());
            if (d.revision() != ++revision || d.id() <= 0 || !review.corroborated()
                    || review.actor() <= 0 || review.simulated() != source.simulated()
                    || review.evidence() != null || (d.relatedId() != null && target == null)
                    || (!source.simulated() && (review.actor() == source.creator()
                        || (target != null && review.actor() == target.source.creator())))) {
                reasons.add(INVALID_HISTORY);
            }
            try {
                d.outcome().validate(d.reason(), d.relatedId());
                source.validate(d.outcome(), target == null ? null : target.source);
            } catch (IllegalArgumentException | WarehouseReviewConflictException invalid) {
                reasons.add(INVALID_HISTORY);
            }
            if (d.outcome() == CONFIRMED_DUPLICATE) {
                if (canonical != null && !canonical.equals(d.relatedId())) {
                    reasons.add(INVALID_HISTORY);
                }
                canonical = d.relatedId();
            } else if (canonical != null && d.outcome() == CONFIRMED_RECEIPT) {
                reasons.add(INVALID_HISTORY);
            }
        }
        if (reviews.isEmpty() || reasons.contains(INVALID_HISTORY)) {
            return;
        }
        effective = reviews.getLast().decision();
        switch (effective.outcome()) {
            case CONFIRMED_DUPLICATE -> reasons.add(DUPLICATE);
            case REJECTED_CORRECTION -> reasons.add(Reason.REJECTED_CORRECTION);
            case UNRESOLVED -> reasons.add(effective.reason() == WarehouseReviewReason.AMBIGUOUS_RECEIPT_LINES
                    ? AMBIGUOUS_RECEIPT_LINES : CONFLICTING_RECEIPT_DETAILS);
            case INSUFFICIENT_EVIDENCE -> reasons.add(MISSING_REQUIRED_EVIDENCE);
            default -> { }
        }
    }

    boolean uncertain() {
        return reasons.stream().anyMatch(r -> ReceiptEvaluator.status(r) != Status.DETERMINATE);
    }

    boolean countable() {
        return !uncertain() && !reasons.contains(EXCLUDED_DOCUMENT)
                && !reasons.contains(DUPLICATE) && !reasons.contains(SUPERSEDED);
    }

    Document result() {
        var selected = Optional.ofNullable(effective).filter(d -> !uncertain()
                || d.outcome() == UNRESOLVED || d.outcome() == INSUFFICIENT_EVIDENCE);
        return new Document(source.id(), source.duplicateOf(), source.supersedes(),
                entries.stream().map(Entry::id).toList(),
                entries.stream().filter(l -> !countable() || !eligible(l)).map(Entry::id).toList(),
                reviews.stream().map(Review::decision).toList(), selected, reasons);
    }
}
