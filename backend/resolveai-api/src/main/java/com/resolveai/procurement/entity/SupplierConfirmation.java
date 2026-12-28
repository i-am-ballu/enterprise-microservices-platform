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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** One supplier statement in the PO line's snapshot unit. Never warehouse receipt evidence. */
@Entity
@Immutable
@Table(name = "supplier_confirmation")
public class SupplierConfirmation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "confirmation_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long confirmationId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false, updatable = false)
    private Supplier supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "po_line_id", nullable = false, updatable = false)
    private PurchaseOrderLine purchaseOrderLine;

    @Column(name = "supplier_reference", nullable = false, length = 100, updatable = false)
    private String supplierReference;

    @Column(name = "document_revision", nullable = false, updatable = false)
    private int documentRevision;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "confirmation_type", nullable = false, length = 30, updatable = false)
    private SupplierConfirmationType confirmationType;

    @Column(name = "confirmed_quantity", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal confirmedQuantity;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "promised_at", columnDefinition = "DATETIME(3)", updatable = false)
    private LocalDateTime promisedAt;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime recordedAt;

    @Column(name = "is_simulated", nullable = false, columnDefinition = "BOOLEAN", updatable = false)
    private boolean simulated;

    @Column(name = "source_reference", nullable = false, length = 255, updatable = false)
    private String sourceReference;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supersedes_confirmation_id", updatable = false)
    private SupplierConfirmation supersedes;

    protected SupplierConfirmation() {
    }

    public SupplierConfirmation(PurchaseOrderLine line, String supplierReference, int documentRevision,
                                SupplierConfirmationType type, BigDecimal quantity, OffsetDateTime promisedAt,
                                boolean simulated, String sourceReference, SupplierConfirmation supersedes) {
        if (line == null || type == null || documentRevision <= 0) {
            throw new IllegalArgumentException("An order line, statement type and positive revision are required");
        }
        this.purchaseOrderLine = line;
        this.purchaseOrder = line.getPurchaseOrder();
        this.supplier = purchaseOrder.getSupplier();
        if (purchaseOrder.isSimulated() != simulated) {
            throw new IllegalArgumentException("Statement and order simulation contexts must match");
        }
        this.simulated = simulated;
        this.supplierReference = MasterFields.text(supplierReference, "supplierReference", 100);
        this.sourceReference = MasterFields.text(sourceReference, "sourceReference", 255);
        this.documentRevision = documentRevision;
        this.confirmationType = type;
        this.confirmedQuantity = type == SupplierConfirmationType.DELIVERY_CLAIM
                && quantity != null && quantity.signum() == 0
                ? BigDecimal.ZERO.setScale(4) : ProcurementQuantity.positive(quantity);
        if (type == SupplierConfirmationType.DELIVERY_COMMITMENT && promisedAt == null) {
            throw new IllegalArgumentException("A commitment requires a promised timestamp");
        }
        if (promisedAt != null) {
            if (promisedAt.getNano() % 1_000_000 != 0) {
                throw new IllegalArgumentException("Promised timestamp must be exact to milliseconds");
            }
            this.promisedAt = LocalDateTime.ofInstant(promisedAt.toInstant(), ZoneOffset.UTC);
            if (this.promisedAt.getYear() < 1000 || this.promisedAt.getYear() > 9999) {
                throw new IllegalArgumentException("Promised timestamp is outside MySQL DATETIME range");
            }
        }
        if (supersedes != null) {
            validatePredecessor(supersedes);
        }
        this.supersedes = supersedes;
    }

    private void validatePredecessor(SupplierConfirmation prior) {
        // A new immutable row can only point backwards to a persisted, lower revision.
        if (prior.getConfirmationId() == null || prior.getDocumentRevision() >= documentRevision
                || !supplierReference.equals(prior.getSupplierReference())
                || confirmationType != prior.getConfirmationType() || simulated != prior.isSimulated()
                || purchaseOrderLine.getPoLineId() == null
                || !purchaseOrderLine.getPoLineId().equals(prior.getPurchaseOrderLine().getPoLineId())
                || !purchaseOrder.getPurchaseOrderId().equals(prior.getPurchaseOrder().getPurchaseOrderId())
                || !supplier.getSupplierId().equals(prior.getSupplier().getSupplierId())) {
            throw new IllegalArgumentException("Correction must follow an earlier revision of the same statement");
        }
    }

    public Long getConfirmationId() {
        return confirmationId;
    }

    public PurchaseOrder getPurchaseOrder() {
        return purchaseOrder;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public PurchaseOrderLine getPurchaseOrderLine() {
        return purchaseOrderLine;
    }

    public String getSupplierReference() {
        return supplierReference;
    }

    public int getDocumentRevision() {
        return documentRevision;
    }

    public SupplierConfirmationType getConfirmationType() {
        return confirmationType;
    }

    public BigDecimal getConfirmedQuantity() {
        return confirmedQuantity;
    }

    public LocalDateTime getPromisedAt() {
        return promisedAt;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }

    public boolean isSimulated() {
        return simulated;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public SupplierConfirmation getSupersedes() {
        return supersedes;
    }
}
