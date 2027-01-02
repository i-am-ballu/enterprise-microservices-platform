package com.resolveai.audit;

/** Stable persisted codes. Extend together with the owning module's approved commands. */
public enum AuditAction {
    INVOICE_REVIEW_REQUESTED(AuditEntityType.INVOICE_REVIEW),
    INVOICE_REVIEW_STARTED(AuditEntityType.INVOICE_REVIEW),
    INVOICE_APPROVED(AuditEntityType.INVOICE_REVIEW),
    INVOICE_REJECTED(AuditEntityType.INVOICE_REVIEW),
    INVOICE_REVIEW_DENIED(AuditEntityType.INVOICE_REVIEW),
    INVOICE_REQUEST_DENIED(AuditEntityType.DELIVERY_INCIDENT),
    BUSINESS_CASE_CREATED(AuditEntityType.BUSINESS_CASE),
    DELIVERY_INCIDENT_CREATED(AuditEntityType.DELIVERY_INCIDENT),
    INCIDENT_EVIDENCE_CORRELATED(AuditEntityType.DELIVERY_INCIDENT),
    DELIVERY_INCIDENT_RESOLVED(AuditEntityType.DELIVERY_INCIDENT),
    GOODS_RECEIPT_RECORDED(AuditEntityType.GOODS_RECEIPT_NOTE),
    GOODS_RECEIPT_CORRECTED(AuditEntityType.GOODS_RECEIPT_NOTE),
    RECEIPT_CONFLICT_REVIEWED(AuditEntityType.GOODS_RECEIPT_NOTE);

    private final AuditEntityType subject;

    AuditAction(AuditEntityType subject) {
        this.subject = subject;
    }

    AuditEntityType subject() {
        return subject;
    }
}
