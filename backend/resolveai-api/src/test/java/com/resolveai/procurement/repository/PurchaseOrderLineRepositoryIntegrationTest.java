package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.Product;
import com.resolveai.procurement.entity.PurchaseOrderLine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PurchaseOrderLineRepositoryIntegrationTest extends PurchaseOrderTestSupport {

    @Autowired
    PurchaseOrderLineRepository lines;

    @Test
    void ordersLinesWithinEachOrderAndPreservesDecimalBoundaries() {
        var order = saveOrder(code);
        var other = saveOrder(code + "-2");
        var max = new BigDecimal("999999999999999.9999");
        var min = new BigDecimal("0.0001");
        lines.save(new PurchaseOrderLine(order, 2, product, max));
        var first = lines.save(new PurchaseOrderLine(order, 1, product, min));
        lines.save(new PurchaseOrderLine(other, 1, product, BigDecimal.ONE));
        reload();

        var id = order.getPurchaseOrderId();
        assertThat(first.getPoLineId()).isPositive();
        var loaded = lines.findAllByPurchaseOrder_PurchaseOrderIdOrderByLineNumberAsc(id);
        assertThat(loaded).extracting(PurchaseOrderLine::getLineNumber).containsExactly(1, 2);
        assertThat(loaded).extracting(PurchaseOrderLine::getOrderedQuantity).containsExactly(min, max);
        assertThat(lines.findByPurchaseOrder_PurchaseOrderIdAndLineNumber(id, 1)).contains(loaded.getFirst());
        assertThat(lines.findById(first.getPoLineId())).contains(loaded.getFirst());
    }

    @Test
    void retainsSnapshotsAfterMasterChangesAndDeactivation() {
        var saved = lines.save(new PurchaseOrderLine(saveOrder(code), 1, product, BigDecimal.ONE));
        reload();
        jdbc.update("""
                UPDATE product SET description = 'Revised part', unit_of_measure = 'G', active = 0
                WHERE product_id = ?
                """, product.getProductId());
        jdbc.update("UPDATE supplier SET active = 0 WHERE supplier_id = ?", supplier.getSupplierId());
        var line = lines.findById(saved.getPoLineId()).orElseThrow();
        assertThat(line.getProductCode()).isEqualTo(code);
        assertThat(line.getDescription()).isEqualTo("Original part");
        assertThat(line.getUnitOfMeasure()).isEqualTo("KG");
        Product current = line.getProduct();
        assertThat(current.getProductId()).isEqualTo(product.getProductId());
        assertThat(current.getDescription()).isEqualTo("Revised part");
        assertThat(current.getUnitOfMeasure()).isEqualTo("G");
        assertThat(current.isActive()).isFalse();
        assertThat(line.getPurchaseOrder().getSupplier().isActive()).isFalse();
    }

    @Test
    void rejectsDuplicateLineWithinOrder() {
        var order = saveOrder(code);
        lines.save(new PurchaseOrderLine(order, 1, product, BigDecimal.ONE));
        assertThatThrownBy(() -> lines.save(new PurchaseOrderLine(order, 1, product, BigDecimal.TEN)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_po_line_order_number");
    }

    @ParameterizedTest
    @ValueSource(strings = {"order", "product", "number", "quantity"})
    void rejectsInvalidDirectWrites(String invalid) {
        long orderId = invalid.equals("order") ? 0L : saveOrder(code).getPurchaseOrderId();
        long productId = invalid.equals("product") ? 0L : product.getProductId();
        int number = invalid.equals("number") ? 0 : 1;
        int quantity = invalid.equals("quantity") ? 0 : 1;
        String prefix = invalid.equals("order") || invalid.equals("product") ? "fk_" : "chk_";
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO purchase_order_line (purchase_order_id, line_number, product_id,
                    product_code, description, ordered_quantity, unit_of_measure)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, orderId, number, productId, code, product.getDescription(), quantity, product.getUnitOfMeasure()))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining(prefix + "po_line_" + invalid);
    }
}
