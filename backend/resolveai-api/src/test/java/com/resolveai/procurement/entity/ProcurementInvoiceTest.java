package com.resolveai.procurement.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class ProcurementInvoiceTest {
    private final LocalDate date = LocalDate.of(2026, 1, 15);
    private final Supplier supplier = new Supplier("S", "Supplier", true, true);
    private final PurchaseOrder order = new PurchaseOrder("PO", supplier, 1L, date, true);
    private final PurchaseOrderLine line = new PurchaseOrderLine(order, 1,
            new Product("P", "Part", "KG", true, true), BigDecimal.TEN);

    ProcurementInvoiceTest() {
        setField(supplier, "supplierId", 1L);
        setField(order, "purchaseOrderId", 2L);
        setField(line, "poLineId", 3L);
    }

    private ProcurementInvoice invoice(BigDecimal amount, String currency) {
        var invoice = new ProcurementInvoice(order, "  Ab /  01 ", date, amount, currency, " Doc/a ", true);
        setField(invoice, "procurementInvoiceId", 4L);
        return invoice;
    }

    @Test
    void preservesExternalReferencesAndOptionalValues() {
        var invoice = invoice(null, null);
        assertThat(invoice.getSupplierInvoiceNumber()).isEqualTo("Ab /  01");
        assertThat(invoice.getSourceReference()).isEqualTo("Doc/a");
        assertThat(invoice.getSupplier()).isSameAs(supplier);
        assertThat(invoice.getInvoiceAmount()).isNull();
        assertThat(invoice.getCurrencyCode()).isNull();
        assertThat(invoice(null, " inr ").getCurrencyCode()).isEqualTo("INR");
        assertThat(invoice(BigDecimal.ZERO, "usd").getInvoiceAmount()).isEqualTo("0.0000");
    }

    @Test
    void requiresSourceDateNumberAndMatchingSimulation() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoice(order, " ", date, null, null, "doc", true));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoice(order, "a", date, null, null, null, true));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoice(order, "a", null, null, null, "doc", true));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoice(order, "a", date, null, null, "doc", false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "aa", "AAAA", "ÉUR", "ıNR", "U1D"})
    void rejectsInvalidCurrency(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> invoice(null, value));
    }

    @Test
    void requiresCurrencyEvenForZeroMoney() {
        var header = invoice(null, null);
        assertThatIllegalArgumentException().isThrownBy(() -> invoice(BigDecimal.ZERO, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(header, line, BigDecimal.ONE, BigDecimal.ZERO, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(header, line, BigDecimal.ONE, null, BigDecimal.ZERO));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsInvalidTargetIds(Long id) {
        var header = invoice(null, null);
        setField(header, "procurementInvoiceId", id);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(header, line, BigDecimal.ONE, null, null));
        var valid = invoice(null, null);
        setField(line, "poLineId", id);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(valid, line, BigDecimal.ONE, null, null));
        setField(order, "purchaseOrderId", id);
        assertThatIllegalArgumentException().isThrownBy(() -> invoice(null, null));
        setField(order, "purchaseOrderId", 2L);
        setField(supplier, "supplierId", id);
        assertThatIllegalArgumentException().isThrownBy(() -> invoice(null, null));
    }

    @Test
    void rejectsAnotherOrderEvenForSameSupplier() {
        var other = new PurchaseOrder("PO2", supplier, 1L, date, true);
        setField(other, "purchaseOrderId", 5L);
        setField(line, "purchaseOrder", other);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(invoice(null, null), line, BigDecimal.ONE, null, null));
    }

    @Test
    void preservesExactLimitsAndIndependentAmounts() {
        var max = new BigDecimal("999999999999999.9999");
        var price = new BigDecimal("9999999999999.999999");
        var header = invoice(max, "USD");
        var billed = new ProcurementInvoiceLine(header, line, max, price, BigDecimal.ZERO);
        assertThat(header.getInvoiceAmount()).isEqualTo(max);
        assertThat(billed.getInvoicedQuantity()).isEqualTo(max);
        assertThat(billed.getUnitPrice()).isEqualTo(price);
        assertThat(billed.getLineAmount()).isEqualTo("0.0000");
        var partial = new ProcurementInvoiceLine(header, line, new BigDecimal("0.00010"),
                new BigDecimal("0.0000010"), max);
        assertThat(partial.getInvoicedQuantity()).isEqualTo("0.0001");
        assertThat(partial.getUnitPrice()).isEqualTo("0.000001");
        assertThat(partial.getLineAmount()).isEqualTo(max);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.00001", "1000000000000000"})
    void rejectsInvalidAmountsAndQuantities(String input) {
        var value = new BigDecimal(input);
        var header = invoice(null, "USD");
        assertThatIllegalArgumentException().isThrownBy(() -> invoice(value, "USD"));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(header, line, BigDecimal.ONE, null, value));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(header, line, value, null, null));
    }

    @Test
    void requiresPositiveBilling() {
        var header = invoice(null, null);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(header, line, BigDecimal.ZERO, null, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(header, line, null, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.1", "0.0000001", "10000000000000"})
    void rejectsInvalidPrices(String input) {
        var header = invoice(null, "USD");
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProcurementInvoiceLine(header, line, BigDecimal.ONE, new BigDecimal(input), null));
    }
}
