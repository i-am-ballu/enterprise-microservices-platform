package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.ProcurementInvoice;
import com.resolveai.procurement.entity.ProcurementInvoiceLine;
import com.resolveai.procurement.entity.PurchaseOrderLine;
import com.resolveai.procurement.entity.SupplierConfirmation;
import com.resolveai.procurement.entity.SupplierConfirmationType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ProcurementInvoiceLineRepositoryIntegrationTest extends ProcurementInvoiceTestSupport {
    private static final String INSERT = """
            INSERT INTO procurement_invoice_line
            (procurement_invoice_id, purchase_order_id, po_line_id, invoiced_quantity, unit_price, line_amount)
            VALUES (?, ?, ?, ?, ?, ?)
            """;
    private static final BigDecimal THOUSAND = new BigDecimal("1000");

    @Test
    void retainsIndependentStatementsAcrossPartialAndFinalReceipts() {
        var claim = new SupplierConfirmation(poLine, "Doc", 1, SupplierConfirmationType.DELIVERY_CLAIM,
                THOUSAND, null, true, "Archive/Doc", null);
        em.persist(claim);
        var first = saveLine(saveNote("First", 1, null, null), "700");
        var invoice = saveInvoice("Archive/Invoice");
        var billed = invoiceLines.save(new ProcurementInvoiceLine(invoice, poLine, THOUSAND, null, null));
        reload();
        assertThat(lines.findById(first.getGrnLineId()).orElseThrow().getReceivedQuantity()).isEqualByComparingTo("700");
        assertThat(em.find(SupplierConfirmation.class, claim.getConfirmationId()).getConfirmedQuantity())
                .isEqualByComparingTo(THOUSAND);
        verifyOriginal(invoice, billed);

        var last = saveLine(saveNote("Final", 1, null, null), "300");
        reload();
        assertThat(lines.findById(last.getGrnLineId()).orElseThrow().getReceivedQuantity()).isEqualByComparingTo("300");
        verifyOriginal(invoice, billed);
    }

    @Test
    void recordsMatchingReceiptAndBilling() {
        var receipt = saveLine(saveNote("Full", 1, null, null), "1000");
        var invoice = saveInvoice("Archive/Invoice");
        var billed = invoiceLines.save(new ProcurementInvoiceLine(invoice, poLine, THOUSAND, null, null));
        reload();
        assertThat(lines.findById(receipt.getGrnLineId()).orElseThrow().getReceivedQuantity())
                .isEqualByComparingTo(THOUSAND);
        verifyOriginal(invoice, billed);
    }

    private void verifyOriginal(ProcurementInvoice invoice, ProcurementInvoiceLine billed) {
        assertThat(billed.getProcurementInvoiceLineId()).isPositive();
        var stored = invoiceLines.findById(billed.getProcurementInvoiceLineId()).orElseThrow();
        assertThat(stored.getInvoicedQuantity()).isEqualTo("1000.0000");
        assertThat(stored.getUnitPrice()).isNull();
        assertThat(stored.getLineAmount()).isNull();
        var header = stored.getProcurementInvoice();
        assertThat(header.getProcurementInvoiceId()).isEqualTo(invoice.getProcurementInvoiceId());
        assertThat(header.getRecordedAt()).isNotNull().isEqualTo(invoice.getRecordedAt());
        assertThat(header.getSourceReference()).isEqualTo("Archive/Invoice");
        assertThat(header.getSupplierInvoiceNumber()).isEqualTo("Inv / A");
        assertThat(header.getInvoiceDate()).isEqualTo(date);
        assertThat(header.getSupplier().getSupplierId()).isEqualTo(supplier.getSupplierId());
        assertThat(stored.getPurchaseOrder().getPurchaseOrderId()).isEqualTo(order.getPurchaseOrderId());
        var snapshot = stored.getPurchaseOrderLine();
        assertThat(snapshot.getPoLineId()).isEqualTo(poLine.getPoLineId());
        assertThat(snapshot.getOrderedQuantity()).isEqualByComparingTo(THOUSAND);
        assertThat(snapshot.getProductCode()).isEqualTo(code);
        assertThat(snapshot.getDescription()).isEqualTo("Original part");
        assertThat(snapshot.getUnitOfMeasure()).isEqualTo("KG");
    }

    @Test
    void retainsHistoricalContextAfterMasterChanges() {
        var invoice = saveInvoice("Archive/Invoice");
        var billed = invoiceLines.save(new ProcurementInvoiceLine(invoice, poLine, THOUSAND, null, null));
        reload();
        jdbc.update("UPDATE supplier SET active = 0 WHERE supplier_id = ?", supplier.getSupplierId());
        jdbc.update("UPDATE product SET active = 0, description = 'Changed', unit_of_measure = 'EA' WHERE product_id = ?",
                product.getProductId());
        verifyOriginal(invoice, billed);
    }

    @Test
    void preservesRepeatedLinesPartialAndExcessBillingAndUnreconciledMoneyWithoutReceipts() {
        var max = new BigDecimal("999999999999999.9999");
        var price = new BigDecimal("9999999999999.999999");
        var header = invoices.save(new ProcurementInvoice(order, code, date, max, "usd", code, true));
        var partial = invoiceLines.save(new ProcurementInvoiceLine(header, poLine, new BigDecimal("0.0001"),
                price, BigDecimal.ZERO));
        var excess = invoiceLines.save(new ProcurementInvoiceLine(header, poLine, max, BigDecimal.ZERO, BigDecimal.ONE));
        reload();
        var stored = invoices.findById(header.getProcurementInvoiceId()).orElseThrow();
        assertThat(stored.getCurrencyCode()).isEqualTo("USD");
        assertThat(stored.getInvoiceAmount()).isEqualTo(max);
        var entries = invoiceLines.findByProcurementInvoice_ProcurementInvoiceIdOrderByProcurementInvoiceLineIdAsc(
                header.getProcurementInvoiceId());
        assertThat(entries).extracting(ProcurementInvoiceLine::getProcurementInvoiceLineId)
                .containsExactly(partial.getProcurementInvoiceLineId(), excess.getProcurementInvoiceLineId());
        assertThat(entries).extracting(ProcurementInvoiceLine::getInvoicedQuantity)
                .containsExactly(new BigDecimal("0.0001"), max);
        assertThat(entries.getFirst().getUnitPrice()).isEqualTo(price);
        assertThat(entries.getFirst().getLineAmount()).isEqualTo("0.0000");
        assertThat(entries.getLast().getLineAmount()).isEqualTo("1.0000");
        assertThat(invoiceLines.findByPurchaseOrderLine_PoLineIdOrderByProcurementInvoiceLineIdAsc(poLine.getPoLineId()))
                .containsExactlyElementsOf(entries);
    }

    @ParameterizedTest
    @ValueSource(strings = {"zeroHeader", "zeroLine", "zeroOrder", "wrongHeader", "wrongLine"})
    void rejectsInvalidLinks(String field) {
        var header = saveInvoice(code);
        var other = saveOrder(code + "-B");
        var otherLine = new PurchaseOrderLine(other, 1, product, THOUSAND);
        em.persist(otherLine);
        em.flush();
        long orderId = switch (field) {
            case "zeroOrder" -> 0L;
            case "wrongHeader" -> other.getPurchaseOrderId();
            default -> order.getPurchaseOrderId();
        };
        String link = switch (field) {
            case "zeroOrder" -> "(header|po_line)";
            case "wrongHeader", "zeroHeader" -> "header";
            default -> "po_line";
        };
        long lineId = switch (field) {
            case "zeroLine" -> 0L;
            case "wrongHeader", "wrongLine" -> otherLine.getPoLineId();
            default -> poLine.getPoLineId();
        };
        expectConstraint(1452, "fk_proc_invoice_line_" + link, () -> jdbc.update(INSERT,
                field.equals("zeroHeader") ? 0L : header.getProcurementInvoiceId(), orderId, lineId, 1, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"line_quantity", "unit_price", "line_amount"})
    void enforcesLineChecks(String field) {
        var header = invoices.save(new ProcurementInvoice(order, code, date, null, "EUR", code, true));
        em.flush();
        expectConstraint(3819, "chk_proc_invoice_" + field, () -> jdbc.update(INSERT,
                header.getProcurementInvoiceId(), order.getPurchaseOrderId(), poLine.getPoLineId(),
                field.equals("line_quantity") ? 0 : 1, field.equals("unit_price") ? -1 : 0,
                field.equals("line_amount") ? -1 : 0));
    }
}
