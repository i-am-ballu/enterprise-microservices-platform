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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "purchase_order")
public class PurchaseOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "purchase_order_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long purchaseOrderId;

    @Column(name = "po_number", nullable = false, unique = true, updatable = false, length = 50)
    private String poNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false, updatable = false)
    private Supplier supplier;

    @Column(name = "created_by_user_id", nullable = false, updatable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long createdByUserId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 30)
    private PurchaseOrderStatus status;

    @Column(name = "ordered_at", nullable = false, updatable = false)
    private LocalDate orderedAt;

    @Column(name = "is_simulated", nullable = false, updatable = false, columnDefinition = "BOOLEAN")
    private boolean simulated;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime createdAt;

    protected PurchaseOrder() {
    }

    public PurchaseOrder(String poNumber, Supplier supplier, Long createdByUserId,
                         LocalDate orderedAt, boolean simulated) {
        this.poNumber = MasterFields.code(poNumber, "poNumber", 50);
        if (supplier == null || !supplier.isActive() || supplier.isSimulated() != simulated) {
            throw new IllegalArgumentException("An active supplier in the same simulation context is required");
        }
        if (createdByUserId == null || createdByUserId <= 0) {
            throw new IllegalArgumentException("A positive creator ID is required");
        }
        if (orderedAt == null) {
            throw new IllegalArgumentException("Order date is required");
        }
        this.supplier = supplier;
        this.createdByUserId = createdByUserId;
        this.status = PurchaseOrderStatus.OPEN;
        this.orderedAt = orderedAt;
        this.simulated = simulated;
    }

    public Long getPurchaseOrderId() {
        return purchaseOrderId;
    }

    public String getPoNumber() {
        return poNumber;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public Long getCreatedByUserId() {
        return createdByUserId;
    }

    public PurchaseOrderStatus getStatus() {
        return status;
    }

    public LocalDate getOrderedAt() {
        return orderedAt;
    }

    public boolean isSimulated() {
        return simulated;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
