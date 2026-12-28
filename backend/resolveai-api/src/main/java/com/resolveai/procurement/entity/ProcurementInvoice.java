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
import java.time.LocalDate;
import java.time.LocalDateTime;

/** The supplier's original payment request, independent of receipt and review decisions. */
@Entity
@Immutable
@Table(name = "procurement_invoice")
public class ProcurementInvoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "procurement_invoice_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long procurementInvoiceId;

    @Column(name = "supplier_invoice_number", nullable = false, length = 100, updatable = false)
    private String supplierInvoiceNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false, updatable = false)
    private Supplier supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "invoice_date", nullable = false, updatable = false)
    private LocalDate invoiceDate;

    @Column(name = "invoice_amount", precision = 19, scale = 4, updatable = false)
    private BigDecimal invoiceAmount;

    @Column(name = "currency_code", length = 3, updatable = false)
    private String currencyCode;

    @Column(name = "source_reference", nullable = false, length = 255, updatable = false)
    private String sourceReference;

    @Column(name = "is_simulated", nullable = false, columnDefinition = "BOOLEAN", updatable = false)
    private boolean simulated;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "recorded_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime recordedAt;

    protected ProcurementInvoice() {
    }

    public ProcurementInvoice(PurchaseOrder order, String supplierInvoiceNumber, LocalDate invoiceDate,
                              BigDecimal invoiceAmount, String currencyCode, String sourceReference, boolean simulated) {
        if (order == null || order.getPurchaseOrderId() == null || order.getPurchaseOrderId() <= 0
                || order.getSupplier() == null || order.getSupplier().getSupplierId() == null
                || order.getSupplier().getSupplierId() <= 0) {
            throw new IllegalArgumentException("A persisted purchase order and supplier are required");
        }
        if (order.isSimulated() != simulated) {
            throw new IllegalArgumentException("Invoice and order simulation contexts must match");
        }
        if (invoiceDate == null || invoiceDate.getYear() < 1000 || invoiceDate.getYear() > 9999) {
            throw new IllegalArgumentException("An invoice date within the MySQL DATE range is required");
        }
        this.purchaseOrder = order;
        this.supplier = order.getSupplier();
        this.supplierInvoiceNumber = MasterFields.text(supplierInvoiceNumber, "supplierInvoiceNumber", 100);
        this.invoiceDate = invoiceDate;
        this.currencyCode = ProcurementMoney.currency(currencyCode);
        this.invoiceAmount = ProcurementMoney.amount(invoiceAmount, this.currencyCode);
        this.sourceReference = MasterFields.text(sourceReference, "sourceReference", 255);
        this.simulated = simulated;
    }

    public Long getProcurementInvoiceId() {
        return procurementInvoiceId;
    }

    public String getSupplierInvoiceNumber() {
        return supplierInvoiceNumber;
    }

    public Supplier getSupplier() {
        return supplier;
    }

    public PurchaseOrder getPurchaseOrder() {
        return purchaseOrder;
    }

    public LocalDate getInvoiceDate() {
        return invoiceDate;
    }

    public BigDecimal getInvoiceAmount() {
        return invoiceAmount;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public String getSourceReference() {
        return sourceReference;
    }

    public boolean isSimulated() {
        return simulated;
    }

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }
}
