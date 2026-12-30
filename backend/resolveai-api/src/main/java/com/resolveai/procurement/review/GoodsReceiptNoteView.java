package com.resolveai.procurement.review;

import com.resolveai.procurement.entity.GoodsReceiptDocumentStatus;

import static com.resolveai.procurement.entity.GoodsReceiptDocumentStatus.*;

record GoodsReceiptNoteView(long id, long supplier, long order, boolean simulated, long creator,
                            GoodsReceiptDocumentStatus status, Long supersedes, Long duplicateOf,
                            String number, int revision) {
    private boolean positiveStatus() {
        return status == ACCEPTED || status == POSTED;
    }

    boolean standalone() {
        return supersedes == null && duplicateOf == null;
    }

    void validate(WarehouseReviewOutcome outcome, GoodsReceiptNoteView related) {
        if (related != null && (related.id == id || supplier != related.supplier
                || order != related.order || simulated != related.simulated)) {
            throw new IllegalArgumentException("Receipt context mismatch");
        }
        boolean original = related != null && related.standalone() && related.positiveStatus();
        boolean supported = switch (outcome) {
            case CONFIRMED_RECEIPT -> positiveStatus() && standalone() && related == null;
            case CONFIRMED_DUPLICATE -> original && positiveStatus() && supersedes == null
                    && (duplicateOf == null || duplicateOf == related.id);
            case CONFIRMED_REPLACEMENT -> original && supersedes != null && supersedes == related.id
                    && duplicateOf == null && status != REJECTED
                    && (!number.equals(related.number) || revision > related.revision);
            case REJECTED_CORRECTION -> original && standalone() && status == REJECTED;
            case UNRESOLVED, INSUFFICIENT_EVIDENCE -> true;
        };
        if (!supported) {
            throw new WarehouseReviewConflictException("Unsupported receipt relationship or source status");
        }
    }
}
