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
@Table(name = "production_requirement")
public class ProductionRequirement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "production_requirement_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long productionRequirementId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "po_line_id", nullable = false, updatable = false)
    private PurchaseOrderLine purchaseOrderLine;

    @Column(name = "required_quantity", precision = 19, scale = 4, nullable = false, updatable = false)
    private BigDecimal requiredQuantity;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "required_by", nullable = false, updatable = false, columnDefinition = "DATETIME(3)")
    private LocalDateTime requiredBy;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime recordedAt;

    @Column(name = "source_reference", nullable = false, length = 255, updatable = false)
    private String sourceReference;

    @Column(name = "is_simulated", nullable = false, updatable = false, columnDefinition = "BOOLEAN")
    private boolean simulated;

    protected ProductionRequirement() {
    }

    public ProductionRequirement(PurchaseOrderLine purchaseOrderLine, BigDecimal requiredQuantity, OffsetDateTime requiredBy,
                                 String sourceReference, boolean simulated) {
        if (purchaseOrderLine == null || purchaseOrderLine.getPoLineId() == null || purchaseOrderLine.getPoLineId() <= 0) {
            throw new IllegalArgumentException("A persisted purchase order line is required");
        }
        if (purchaseOrderLine.getPurchaseOrder().isSimulated() != simulated) {
            throw new IllegalArgumentException("Simulation contexts must match");
        }
        this.purchaseOrderLine = purchaseOrderLine;
        this.requiredQuantity = ProcurementQuantity.positive(requiredQuantity);
        this.requiredBy = ProcurementTime.utcMillis(requiredBy);
        this.sourceReference = MasterFields.text(sourceReference, "sourceReference", 255);
        this.simulated = simulated;
    }

    public Long getProductionRequirementId() {
        return productionRequirementId;
    }

    public PurchaseOrderLine getPurchaseOrderLine() {
        return purchaseOrderLine;
    }

    public BigDecimal getRequiredQuantity() {
        return requiredQuantity;
    }

    public String getUnitOfMeasure() {
        return purchaseOrderLine.getUnitOfMeasure();
    }

    public LocalDateTime getRequiredBy() {
        return requiredBy;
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
