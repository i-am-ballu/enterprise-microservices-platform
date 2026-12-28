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
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;

@Entity
@Immutable
@Table(name = "procurement_invoice_line")
public class ProcurementInvoiceLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "procurement_invoice_line_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long procurementInvoiceLineId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "procurement_invoice_id", nullable = false, updatable = false)
    private ProcurementInvoice procurementInvoice;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "po_line_id", nullable = false, updatable = false)
    private PurchaseOrderLine purchaseOrderLine;

    @Column(name = "invoiced_quantity", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal invoicedQuantity;

    @Column(name = "unit_price", precision = 19, scale = 6, updatable = false)
    private BigDecimal unitPrice;

    @Column(name = "line_amount", precision = 19, scale = 4, updatable = false)
    private BigDecimal lineAmount;

    protected ProcurementInvoiceLine() {
    }

    public ProcurementInvoiceLine(ProcurementInvoice invoice, PurchaseOrderLine line, BigDecimal invoicedQuantity,
                                  BigDecimal unitPrice, BigDecimal lineAmount) {
        if (invoice == null || invoice.getProcurementInvoiceId() == null || invoice.getProcurementInvoiceId() <= 0
                || line == null || line.getPoLineId() == null || line.getPoLineId() <= 0) {
            throw new IllegalArgumentException("A persisted invoice and purchase order line are required");
        }
        this.purchaseOrder = invoice.getPurchaseOrder();
        if (purchaseOrder.getPurchaseOrderId() == null || purchaseOrder.getPurchaseOrderId() <= 0
                || !purchaseOrder.getPurchaseOrderId().equals(line.getPurchaseOrder().getPurchaseOrderId())) {
            throw new IllegalArgumentException("The billed line must belong to the invoice's purchase order");
        }
        this.procurementInvoice = invoice;
        this.purchaseOrderLine = line;
        this.invoicedQuantity = ProcurementQuantity.positive(invoicedQuantity);
        this.unitPrice = ProcurementMoney.unitPrice(unitPrice, invoice.getCurrencyCode());
        this.lineAmount = ProcurementMoney.amount(lineAmount, invoice.getCurrencyCode());
    }

    public Long getProcurementInvoiceLineId() {
        return procurementInvoiceLineId;
    }

    public ProcurementInvoice getProcurementInvoice() {
        return procurementInvoice;
    }

    public PurchaseOrder getPurchaseOrder() {
        return purchaseOrder;
    }

    public PurchaseOrderLine getPurchaseOrderLine() {
        return purchaseOrderLine;
    }

    public BigDecimal getInvoicedQuantity() {
        return invoicedQuantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getLineAmount() {
        return lineAmount;
    }
}
