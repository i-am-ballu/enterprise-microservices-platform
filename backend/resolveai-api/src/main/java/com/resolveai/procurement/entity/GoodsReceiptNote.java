package com.resolveai.procurement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Immutable
@Table(name = "goods_receipt_note")
public class GoodsReceiptNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "grn_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long grnId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false, updatable = false)
    private Supplier supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "source_grn_number", nullable = false, updatable = false, length = 100)
    private String sourceGrnNumber;

    @Column(name = "document_revision", nullable = false, updatable = false)
    private int documentRevision;

    @Column(name = "receipt_date", nullable = false, updatable = false)
    private LocalDate receiptDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "document_status", nullable = false, updatable = false, length = 30)
    private GoodsReceiptDocumentStatus documentStatus;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supersedes_grn_id", updatable = false)
    private GoodsReceiptNote supersedes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "duplicate_of_grn_id", updatable = false)
    private GoodsReceiptNote duplicateOf;

    @Column(name = "is_simulated", nullable = false, updatable = false,
            columnDefinition = "BOOLEAN")
    private boolean simulated;

    @Column(name = "source_reference", nullable = false, updatable = false, length = 255)
    private String sourceReference;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime recordedAt;

    @Column(name = "recorded_by_user_id", nullable = false, updatable = false,
            columnDefinition = "BIGINT UNSIGNED")
    private Long recordedByUserId;

    protected GoodsReceiptNote() {
    }

    public GoodsReceiptNote(PurchaseOrder order, String sourceGrnNumber, int documentRevision,
                            LocalDate receiptDate, GoodsReceiptDocumentStatus documentStatus,
                            boolean simulated, String sourceReference, Long recordedByUserId,
                            GoodsReceiptNote supersedes, GoodsReceiptNote duplicateOf) {
        if (order == null || order.isSimulated() != simulated) {
            throw new IllegalArgumentException("An order in the same simulation context is required");
        }
        if (documentRevision <= 0 || receiptDate == null || documentStatus == null) {
            throw new IllegalArgumentException("A positive revision, receipt date and source status are required");
        }
        if (recordedByUserId == null || recordedByUserId <= 0) {
            throw new IllegalArgumentException("A positive recording user ID is required");
        }
        if (supersedes != null && duplicateOf != null) {
            throw new IllegalArgumentException("A duplicate cannot be a correction");
        }
        // A rejected attempt must leave the unique successor slot available.
        if (supersedes != null && documentStatus == GoodsReceiptDocumentStatus.REJECTED) {
            throw new IllegalArgumentException("A rejected attempt cannot supersede a receipt");
        }
        this.purchaseOrder = order;
        this.supplier = order.getSupplier();
        this.sourceGrnNumber = MasterFields.text(sourceGrnNumber, "sourceGrnNumber", 100);
        this.documentRevision = documentRevision;
        this.receiptDate = receiptDate;
        this.documentStatus = documentStatus;
        this.simulated = simulated;
        this.sourceReference = MasterFields.text(sourceReference, "sourceReference", 255);
        this.recordedByUserId = recordedByUserId;
        if (supersedes != null || duplicateOf != null) {
            validateTarget(supersedes != null ? supersedes : duplicateOf, supersedes != null);
        }
        this.supersedes = supersedes;
        this.duplicateOf = duplicateOf;
    }

    private void validateTarget(GoodsReceiptNote target, boolean correction) {
        if (target == this || target.getGrnId() == null || target.getGrnId() <= 0
                || target.getDuplicateOf() != null
                || target.isSimulated() != simulated
                || supplier.getSupplierId() == null || !supplier.getSupplierId().equals(target.getSupplier().getSupplierId())
                || purchaseOrder.getPurchaseOrderId() == null
                || !purchaseOrder.getPurchaseOrderId().equals(target.getPurchaseOrder().getPurchaseOrderId())) {
            throw new IllegalArgumentException("Link requires an existing non-duplicate for the same supplier and order");
        }
        if (sourceGrnNumber.equals(target.getSourceGrnNumber())) {
            if (documentRevision == target.getDocumentRevision()) {
                throw new IllegalArgumentException("A document cannot link to its own identity");
            }
            if (correction && documentRevision < target.getDocumentRevision()) {
                throw new IllegalArgumentException("A same-number replacement requires a higher revision");
            }
        }
    }

    public Long getGrnId() {
        return grnId;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public PurchaseOrder getPurchaseOrder() {
        return purchaseOrder;
    }

    public String getSourceGrnNumber() {
        return sourceGrnNumber;
    }

    public int getDocumentRevision() {
        return documentRevision;
    }

    public LocalDate getReceiptDate() {
        return receiptDate;
    }

    public GoodsReceiptDocumentStatus getDocumentStatus() {
        return documentStatus;
    }

    public GoodsReceiptNote getSupersedes() {
        return supersedes;
    }

    public GoodsReceiptNote getDuplicateOf() {
        return duplicateOf;
    }

    public boolean isSimulated() {
        return simulated;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }

    public Long getRecordedByUserId() {
        return recordedByUserId;
    }
}
