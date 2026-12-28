package com.resolveai.procurement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

@Entity
@Immutable
@Table(name = "inventory_snapshot")
public class InventorySnapshot {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "inventory_snapshot_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long inventorySnapshotId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "usable_quantity", precision = 19, scale = 4, nullable = false, updatable = false)
    private BigDecimal usableQuantity;

    @Column(name = "unit_of_measure", length = 30, nullable = false, updatable = false)
    private String unitOfMeasure;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "snapshot_at", nullable = false, updatable = false, columnDefinition = "DATETIME(3)")
    private LocalDateTime snapshotAt;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime recordedAt;

    @Column(name = "source_reference", nullable = false, length = 255, updatable = false)
    private String sourceReference;

    @Column(name = "is_simulated", nullable = false, updatable = false, columnDefinition = "BOOLEAN")
    private boolean simulated;

    protected InventorySnapshot() {
    }

    public InventorySnapshot(Product product, BigDecimal usableQuantity, String sourceUnit, OffsetDateTime snapshotAt,
                             String sourceReference, boolean simulated) {
        if (product == null || product.getProductId() == null || product.getProductId() <= 0) {
            throw new IllegalArgumentException("A persisted product is required");
        }
        if (product.isSimulated() != simulated) {
            throw new IllegalArgumentException("Simulation contexts must match");
        }
        if (!product.getUnitOfMeasure().equals(MasterFields.code(sourceUnit, "sourceUnit", 30))) {
            throw new IllegalArgumentException("Reconcile the source unit before recording inventory");
        }
        this.unitOfMeasure = product.getUnitOfMeasure();
        this.product = product;
        this.usableQuantity = ProcurementQuantity.nonNegative(usableQuantity);
        this.snapshotAt = ProcurementTime.utcMillis(snapshotAt);
        this.sourceReference = MasterFields.text(sourceReference, "sourceReference", 255);
        this.simulated = simulated;
    }

    public Long getInventorySnapshotId() {
        return inventorySnapshotId;
    }

    public Product getProduct() {
        return product;
    }

    public BigDecimal getUsableQuantity() {
        return usableQuantity;
    }

    public String getUnitOfMeasure() {
        return unitOfMeasure;
    }

    public LocalDateTime getSnapshotAt() {
        return snapshotAt;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public boolean isSimulated() {
        return simulated;
    }
}
