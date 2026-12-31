package com.resolveai.procurement.review;

import java.util.*;

import static com.resolveai.procurement.review.ReceiptAssessment.Reason.*;
import static com.resolveai.procurement.review.WarehouseReviewOutcome.CONFIRMED_DUPLICATE;
import static com.resolveai.procurement.review.WarehouseReviewOutcome.CONFIRMED_REPLACEMENT;

/** Only direct edges to an original are supported. An unsupported component is never partly counted. */
final class ReceiptRelationships {
    private final Map<Long, ReceiptDocument> documents;
    private final Map<Long, ReceiptDocument> replacements = new HashMap<>();
    private final Set<Long> duplicateTargets = new HashSet<>();
    private final Set<Long> dependents = new HashSet<>();

    ReceiptRelationships(Map<Long, ReceiptDocument> documents) {
        this.documents = documents;
    }

    void evaluate() {
        Map<Long, List<ReceiptDocument>> numbers = new HashMap<>();
        for (var doc : documents.values()) {
            numbers.computeIfAbsent(doc.header.numberGroup(), k -> new ArrayList<>()).add(doc);
            var source = doc.source;
            if (source.duplicateOf() != null) {
                duplicate(doc, source.duplicateOf());
            }
            if (source.supersedes() != null) {
                replacement(doc, source.supersedes());
            }
            for (var review : doc.reviews) {
                var decision = review.decision();
                if (decision.outcome() == CONFIRMED_DUPLICATE && decision.relatedId() != null) {
                    duplicate(doc, decision.relatedId());
                } else if (decision.relatedId() != null
                        && decision.outcome() != WarehouseReviewOutcome.REJECTED_CORRECTION
                        && (decision.equals(doc.effective)
                        || doc.reasons.contains(INVALID_HISTORY))) {
                    link(doc, decision.relatedId());
                }
            }
        }
        for (var group : numbers.values()) {
            if (group.size() > 1) {
                checkIdentity(group);
            }
        }
        for (var doc : documents.values()) {
            long id = doc.source.id();
            if ((dependents.contains(id) && (duplicateTargets.contains(id) || replacements.containsKey(id)))
                    || (duplicateTargets.contains(id) && replacements.containsKey(id))) {
                doc.reasons.add(UNSUPPORTED_RELATIONSHIP);
            }
        }
        propagateUncertainty();
        replacements.forEach((id, next) -> {
            if (!next.uncertain() && next.effective != null && next.effective.outcome() == CONFIRMED_REPLACEMENT) {
                documents.get(id).reasons.add(SUPERSEDED);
            }
        });
    }

    private ReceiptDocument link(ReceiptDocument doc, long id) {
        var target = documents.get(id);
        if (target == null || doc == target) {
            doc.reasons.add(UNSUPPORTED_RELATIONSHIP);
            return null;
        }
        doc.neighbours.add(target);
        target.neighbours.add(doc);
        return target;
    }

    private void duplicate(ReceiptDocument doc, long id) {
        dependents.add(doc.source.id());
        duplicateTargets.add(id);
        doc.reasons.add(DUPLICATE);
        var target = link(doc, id);
        if (target == null || !target.source.standalone() || doc.source.supersedes() != null
                || target.reasons.contains(EXCLUDED_DOCUMENT)) {
            doc.reasons.add(UNSUPPORTED_RELATIONSHIP);
        }
    }

    private void replacement(ReceiptDocument doc, long id) {
        dependents.add(doc.source.id());
        var prior = link(doc, id);
        if (prior == null || !prior.source.standalone() || replacements.putIfAbsent(id, doc) != null
                || doc.header.recorded() == null || prior.header.recorded() == null
                || doc.header.recorded().isBefore(prior.header.recorded())
                || (doc.header.numberGroup() == prior.header.numberGroup()
                    && doc.source.revision() <= prior.source.revision())) {
            doc.reasons.add(UNSUPPORTED_RELATIONSHIP);
        }
        if (doc.effective == null || doc.effective.outcome() != CONFIRMED_REPLACEMENT) {
            doc.reasons.add(PENDING_CORRECTION);
        }
    }

    // Database collation identifies candidates. Only explicit direct relationships resolve them.
    private void checkIdentity(List<ReceiptDocument> group) {
        var roots = group.stream().filter(d -> !dependents.contains(d.source.id())
                && !d.reasons.contains(REJECTED_CORRECTION)).toList();
        if (roots.size() == 1) {
            long root = roots.getFirst().source.id();
            if (group.stream().allMatch(d -> d.source.id() == root || Objects.equals(d.source.supersedes(), root)
                    || Objects.equals(d.source.duplicateOf(), root)
                    || (d.effective != null && Objects.equals(d.effective.relatedId(), root)
                        && (d.effective.outcome() == CONFIRMED_DUPLICATE
                            || d.effective.outcome() == WarehouseReviewOutcome.REJECTED_CORRECTION)))) {
                return;
            }
        }
        group.forEach(d -> d.reasons.add(SOURCE_COLLISION));
    }

    private void propagateUncertainty() {
        var queue = new ArrayDeque<ReceiptDocument>();
        documents.values().stream().filter(ReceiptDocument::uncertain).forEach(queue::add);
        while (!queue.isEmpty()) {
            for (var next : queue.remove().neighbours) {
                if (!next.uncertain()) {
                    next.reasons.add(RELATED_UNCERTAINTY);
                    queue.add(next);
                }
            }
        }
    }
}
