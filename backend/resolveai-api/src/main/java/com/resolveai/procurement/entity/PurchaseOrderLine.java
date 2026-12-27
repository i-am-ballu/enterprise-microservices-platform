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

import java.math.BigDecimal;
import java.math.RoundingMode;

@Entity
@Table(name = "purchase_order_line")
public class PurchaseOrderLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "po_line_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long poLineId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "line_number", nullable = false, updatable = false)
    private int lineNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "product_code", nullable = false, updatable = false, length = 50)
    private String productCode;

    @Column(name = "description", nullable = false, updatable = false, length = 255)
    private String description;

    @Column(name = "ordered_quantity", nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal orderedQuantity;

    @Column(name = "unit_of_measure", nullable = false, updatable = false, length = 30)
    private String unitOfMeasure;

    protected PurchaseOrderLine() {
    }

    public PurchaseOrderLine(PurchaseOrder purchaseOrder, int lineNumber, Product product,
                             BigDecimal orderedQuantity) {
        if (purchaseOrder == null || lineNumber <= 0) {
            throw new IllegalArgumentException("A purchase order and positive line number are required");
        }
        if (product == null || !product.isActive() || product.isSimulated() != purchaseOrder.isSimulated()) {
            throw new IllegalArgumentException("An active product in the same simulation context is required");
        }
        this.purchaseOrder = purchaseOrder;
        this.lineNumber = lineNumber;
        this.product = product;
        this.productCode = product.getProductCode();
        this.description = product.getDescription();
        this.unitOfMeasure = product.getUnitOfMeasure();
        this.orderedQuantity = exactQuantity(orderedQuantity);
    }

    private static BigDecimal exactQuantity(BigDecimal value) {
        if (value == null || value.signum() <= 0) {
            throw new IllegalArgumentException("Ordered quantity must be positive");
        }
        // Bound the exponent before rescaling, including scientific notation.
        long integerDigits = (long) value.precision() - value.scale();
        if (integerDigits > 15 || integerDigits < -3) {
            throw new IllegalArgumentException("Ordered quantity is outside DECIMAL(19,4)");
        }
        try {
            return value.setScale(4, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Ordered quantity requires rounding", ex);
        }
    }

    public Long getPoLineId() {
        return poLineId;
    }

    public PurchaseOrder getPurchaseOrder() {
        return purchaseOrder;
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public Product getProduct() {
        return product;
    }

    public String getProductCode() {
        return productCode;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getOrderedQuantity() {
        return orderedQuantity;
    }

    public String getUnitOfMeasure() {
        return unitOfMeasure;
    }
}
