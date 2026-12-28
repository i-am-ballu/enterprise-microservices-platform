package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.ProcurementInvoice;
import com.resolveai.procurement.entity.PurchaseOrder;
import com.resolveai.procurement.entity.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ProcurementInvoiceRepositoryIntegrationTest extends ProcurementInvoiceTestSupport {
    private static final String INSERT = """
            INSERT INTO procurement_invoice
            (supplier_invoice_number, supplier_id, purchase_order_id, invoice_date, source_reference,
             is_simulated, invoice_amount, currency_code)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    @Test
    void retainsDistinctCandidatesAndGeneratedUtcTimeBeforeAnyReceipt() {
        var first = saveInvoice("Archive/A");
        var second = saveInvoice("Archive/B");
        var other = new Supplier(code + "-B", "Other", true, true);
        em.persist(other);
        var otherOrder = orders.save(new PurchaseOrder(code + "-B", other, creatorId, date, true));
        invoices.save(new ProcurementInvoice(otherOrder, "Inv / A", date, null, null, "Archive/A", true));
        reload();
        Long id = first.getProcurementInvoiceId();
        assertThat(id).isPositive();
        var stored = invoices.findById(id).orElseThrow();
        assertThat(stored.getInvoiceDate()).isEqualTo(date);
        assertThat(stored.getSupplierInvoiceNumber()).isEqualTo("Inv / A");
        assertThat(stored.getInvoiceAmount()).isNull();
        assertThat(stored.getCurrencyCode()).isNull();
        assertThat(stored.isSimulated()).isTrue();
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        String raw = jdbc.queryForObject("""
                SELECT CAST(recorded_at AS CHAR) FROM procurement_invoice WHERE procurement_invoice_id = ?
                """, String.class, id);
        assertThat(raw).matches(".*\\.[0-9]{3}");
        assertThat(first.getRecordedAt()).isEqualTo(LocalDateTime.parse(raw.replace(' ', 'T')));
        assertThat(stored.getRecordedAt()).isEqualTo(first.getRecordedAt());
        assertThat(invoices.findBySupplier_SupplierIdAndSupplierInvoiceNumberOrderByRecordedAtAscProcurementInvoiceIdAsc(
                supplier.getSupplierId(), "Inv / A")).extracting(ProcurementInvoice::getProcurementInvoiceId)
                .containsExactly(id, second.getProcurementInvoiceId());
        assertThat(invoices.findBySupplier_SupplierIdAndSourceReferenceOrderByRecordedAtAscProcurementInvoiceIdAsc(
                supplier.getSupplierId(), "Archive/A")).containsExactly(stored);
        assertThat(invoices.findByPurchaseOrder_PurchaseOrderIdOrderByRecordedAtAscProcurementInvoiceIdAsc(
                order.getPurchaseOrderId())).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"usd", "ÉUR", "U1D", "US"})
    void rejectsInvalidStoredCurrency(String currency) {
        expectConstraint(3819, "chk_proc_invoice_currency", () -> jdbc.update(INSERT, code, supplier.getSupplierId(),
                order.getPurchaseOrderId(), date, code, true, null, currency));
    }

    @ParameterizedTest
    @ValueSource(strings = {"number", "source", "simulated", "amount", "amount_currency"})
    void checksHeader(String field) {
        expectConstraint(3819, "chk_proc_invoice_" + field, () -> jdbc.update(INSERT,
                field.equals("number") ? " " : code, supplier.getSupplierId(), order.getPurchaseOrderId(), date,
                field.equals("source") ? " " : code, field.equals("simulated") ? 2 : 1,
                field.equals("amount") ? -1 : 0, field.equals("amount_currency") ? null : "USD"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"zeroSupplier", "zeroOrder", "otherSupplier"})
    void rejectsInvalidOrderSupplierPair(String field) {
        var other = new Supplier(code + "-B", "Other", true, true);
        em.persist(other);
        em.flush();
        long supplierId = switch (field) {
            case "zeroSupplier" -> 0L;
            case "otherSupplier" -> other.getSupplierId();
            default -> supplier.getSupplierId();
        };
        expectConstraint(1452, "fk_proc_invoice_order_supplier", () -> jdbc.update(INSERT, code, supplierId,
                field.equals("zeroOrder") ? 0L : order.getPurchaseOrderId(), date, code, true, null, null));
    }
}
