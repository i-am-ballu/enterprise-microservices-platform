package com.resolveai.procurement.review;

import com.resolveai.procurement.assessment.ProcurementDiscrepancySource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;

import static com.resolveai.procurement.entity.SupplierConfirmationType.*;

@Component
class ProcurementDiscrepancySourceAdapter implements ProcurementDiscrepancySource {
    private final ReceiptAssessmentService receipts;
    private final SupplierConfirmationHistoryReader confirmations;

    ProcurementDiscrepancySourceAdapter(ReceiptAssessmentService receipts, SupplierConfirmationHistoryReader confirmations) {
        this.receipts = receipts;
        this.confirmations = confirmations;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Snapshot read(long orderId) {
        // Validates physical isolation and autocommit before the first consistent read.
        var assessment = receipts.assess(orderId, null);
        var rows = confirmations.read(orderId);
        var ids = assessment.lines().stream().map(ReceiptAssessment.Line::poLineId)
                .collect(java.util.stream.Collectors.toSet());
        if (rows.stream().anyMatch(row -> !ids.contains(row.line()))) {
            throw new IllegalStateException("Incomplete order context");
        }
        var history = new SupplierHistoryEvaluator(rows);
        var lines = assessment.lines().stream().sorted(Comparator.comparingLong(ReceiptAssessment.Line::poLineId))
                .map(l -> new Line(l.poLineId(), l.productId(), l.unit(), l.ordered(), l.received(),
                        l.contributingLineIds().stream().sorted().toList(),
                        history.evaluate(l.poLineId(), DELIVERY_CLAIM),
                        history.evaluate(l.poLineId(), DELIVERY_COMMITMENT))).toList();
        var documents = assessment.documents().stream().sorted(Comparator.comparingLong(ReceiptAssessment.Document::grnId))
                .map(d -> new Document(d.grnId(), d.receiptLineIds().stream().sorted().toList(),
                        d.history().stream().map(ReceiptAssessment.Decision::id).toList(),
                        d.reasons().stream().map(Enum::name).sorted().toList())).toList();
        return new Snapshot(orderId, assessment.simulated(), Reliability.valueOf(assessment.status().name()),
                assessment.reasons().stream().map(Enum::name).sorted().toList(), documents, lines);
    }
}
