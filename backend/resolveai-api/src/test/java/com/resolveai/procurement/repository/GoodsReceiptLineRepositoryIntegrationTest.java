package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.GoodsReceiptLine;
import com.resolveai.procurement.entity.GoodsReceiptLineStatus;
import com.resolveai.procurement.entity.GoodsReceiptNote;
import com.resolveai.procurement.entity.PurchaseOrderLine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.transaction.AfterTransaction;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoodsReceiptLineRepositoryIntegrationTest extends GoodsReceiptTestSupport {

    @AfterTransaction
    void receiptFixturesRolledBack() {
        for (var sql : new String[]{
                "SELECT COUNT(*) FROM goods_receipt_line WHERE purchase_order_id = ?",
                "SELECT COUNT(*) FROM goods_receipt_note WHERE purchase_order_id = ?"}) {
            assertThat(jdbc.queryForObject(sql, Long.class, order.getPurchaseOrderId())).isZero();
        }
    }

    @Test
    void preservesTwoIndependentPartialReceipts() {
        var first = saveNote("First", 1, null, null);
        var second = saveNote("Second", 1, null, null);
        saveLine(first, "700");
        saveLine(second, "300");
        reload();

        assertThat(notes.findByPurchaseOrder_PurchaseOrderIdOrderByRecordedAtAscGrnIdAsc(order.getPurchaseOrderId()))
                .extracting(GoodsReceiptNote::getGrnId).containsExactly(first.getGrnId(), second.getGrnId());
        var history = lines.findByPurchaseOrderLine_PoLineIdOrderByGrnLineIdAsc(poLine.getPoLineId());
        assertThat(history).extracting(GoodsReceiptLine::getReceivedQuantity)
                .containsExactly(new BigDecimal("700.0000"), new BigDecimal("300.0000"));
        assertThat(history).extracting(row -> row.getGoodsReceiptNote().getGrnId())
                .containsExactly(first.getGrnId(), second.getGrnId());
    }

    @Test
    void preservesRepeatedEntriesAndHistoricalContext() {
        var second = new PurchaseOrderLine(order, 2, product, BigDecimal.ONE);
        em.persist(second);
        var note = saveNote("A", 1, null, null);
        var a = saveLine(note, "0.0001");
        var b = saveLine(note, "999999999999999.9999");
        var c = lines.save(new GoodsReceiptLine(note, second, BigDecimal.TEN, GoodsReceiptLineStatus.POSTED, " L3 "));
        assertThat(a.getGrnLineId()).isPositive();
        reload();
        jdbc.update("UPDATE product SET description = 'Revised', unit_of_measure = 'G', active = 0 WHERE product_id = ?",
                product.getProductId());
        jdbc.update("UPDATE supplier SET active = 0 WHERE supplier_id = ?", supplier.getSupplierId());

        var entries = lines.findByGoodsReceiptNote_GrnIdOrderByGrnLineIdAsc(note.getGrnId());
        assertThat(entries).extracting(GoodsReceiptLine::getGrnLineId)
                .containsExactly(a.getGrnLineId(), b.getGrnLineId(), c.getGrnLineId());
        assertThat(entries).extracting(GoodsReceiptLine::getReceivedQuantity)
                .containsExactly(new BigDecimal("0.0001"), new BigDecimal("999999999999999.9999"), new BigDecimal("10.0000"));
        assertThat(entries.getLast().getSourceLineReference()).isEqualTo("L3");
        assertThat(entries.getLast().getLineStatus()).isEqualTo(GoodsReceiptLineStatus.POSTED);
        var snapshot = entries.getFirst().getPurchaseOrderLine();
        assertThat(snapshot.getProductCode()).isEqualTo(code);
        assertThat(snapshot.getDescription()).isEqualTo("Original part");
        assertThat(snapshot.getUnitOfMeasure()).isEqualTo("KG");
        assertThat(snapshot.getProduct().getUnitOfMeasure()).isEqualTo("G");
        assertThat(entries.getFirst().getPurchaseOrder().getSupplier().isActive()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"REVERSED", "CANCELLED", "REJECTED"})
    void keepsZeroWhenPermitted(String status) {
        var note = saveNote("A", 1, null, null);
        var saved = lines.save(new GoodsReceiptLine(note, poLine, BigDecimal.ZERO,
                GoodsReceiptLineStatus.valueOf(status), null));
        reload();
        var receipt = lines.findById(saved.getGrnLineId()).orElseThrow();
        assertThat(receipt.getLineStatus().name()).isEqualTo(status);
        assertThat(receipt.getReceivedQuantity()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"header", "po_line"})
    void bothCompositeReferencesMustAgree(String mismatch) {
        var note = saveNote("A", 1, null, null);
        var other = saveOrder(code + "-B");
        var unrelated = new PurchaseOrderLine(other, 1, product, BigDecimal.ONE);
        em.persist(unrelated);
        em.flush();
        Long orderId = mismatch.equals("header") ? other.getPurchaseOrderId() : order.getPurchaseOrderId();
        assertThatThrownBy(() -> insert(note.getGrnId(), orderId, unrelated.getPoLineId(), "POSTED", 1))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("fk_grn_line_" + mismatch);
    }

    @ParameterizedTest
    @CsvSource({"ACCEPTED,0,quantity", "POSTED,0,quantity", "CANCELLED,-1,quantity", "posted,1,status", "OTHER,1,status"})
    void rejectsInvalidDirectWrites(String status, int quantity, String check) {
        var note = saveNote("A", 1, null, null);
        assertThatThrownBy(() -> insert(note.getGrnId(), order.getPurchaseOrderId(), poLine.getPoLineId(), status, quantity))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("chk_grn_line_" + check);
    }

    private void insert(Long grnId, Long orderId, Long lineId, String status, int quantity) {
        jdbc.update("""
                INSERT INTO goods_receipt_line (grn_id, purchase_order_id, po_line_id, received_quantity, line_status)
                VALUES (?, ?, ?, ?, ?)
                """, grnId, orderId, lineId, quantity, status);
    }
}
