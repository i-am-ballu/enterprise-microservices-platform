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
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

@Entity
@Immutable
@Table(name = "goods_receipt_line")
public class GoodsReceiptLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "grn_line_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long grnLineId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grn_id", nullable = false, updatable = false)
    private GoodsReceiptNote goodsReceiptNote;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "po_line_id", nullable = false, updatable = false)
    private PurchaseOrderLine purchaseOrderLine;

    @Column(name = "received_quantity", nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal receivedQuantity;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "line_status", nullable = false, updatable = false, length = 30)
    private GoodsReceiptLineStatus lineStatus;

    @Column(name = "source_line_reference", updatable = false, length = 100)
    private String sourceLineReference;

    protected GoodsReceiptLine() {
    }

    public GoodsReceiptLine(GoodsReceiptNote note, PurchaseOrderLine line, BigDecimal quantity,
                            GoodsReceiptLineStatus status, String sourceLineReference) {
        if (note == null || line == null || status == null) {
            throw new IllegalArgumentException("A receipt, order line and source status are required");
        }
        this.purchaseOrder = note.getPurchaseOrder();
        if (purchaseOrder != line.getPurchaseOrder() && (purchaseOrder.getPurchaseOrderId() == null
                || !purchaseOrder.getPurchaseOrderId().equals(line.getPurchaseOrder().getPurchaseOrderId()))) {
            throw new IllegalArgumentException("Receipt and line must reference the same order");
        }
        this.goodsReceiptNote = note;
        this.purchaseOrderLine = line;
        this.lineStatus = status;
        this.receivedQuantity = switch (status) {
            case ACCEPTED, POSTED -> ProcurementQuantity.positive(quantity);
            case CANCELLED, REVERSED, REJECTED -> quantity != null && quantity.signum() == 0
                    ? BigDecimal.ZERO.setScale(4) : ProcurementQuantity.positive(quantity);
        };
        this.sourceLineReference = sourceLineReference == null ? null
                : MasterFields.text(sourceLineReference, "sourceLineReference", 100);
    }

    public Long getGrnLineId() {
        return grnLineId;
    }

    public GoodsReceiptNote getGoodsReceiptNote() {
        return goodsReceiptNote;
    }

    public PurchaseOrder getPurchaseOrder() {
        return purchaseOrder;
    }

    public PurchaseOrderLine getPurchaseOrderLine() {
        return purchaseOrderLine;
    }

    public BigDecimal getReceivedQuantity() {
        return receivedQuantity;
    }

    public GoodsReceiptLineStatus getLineStatus() {
        return lineStatus;
    }

    public String getSourceLineReference() {
        return sourceLineReference;
    }
}
