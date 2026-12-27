package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.PurchaseOrderStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PurchaseOrderRepositoryIntegrationTest extends PurchaseOrderTestSupport {

    @Test
    void savesHeaderAndReloadsExactUtcCreationTime() {
        assertThat(orders.existsByPoNumber(code)).isFalse();
        var saved = saveOrder(" " + code + " ");
        Long id = saved.getPurchaseOrderId();
        assertThat(id).isPositive();
        String sessionZone = jdbc.queryForObject("SELECT @@session.time_zone", String.class);
        assertThat(ZoneOffset.of(sessionZone)).isEqualTo(ZoneOffset.UTC);
        String raw = jdbc.queryForObject("""
                SELECT CAST(created_at AS CHAR) FROM purchase_order WHERE purchase_order_id = ?
                """, String.class, id);
        assertThat(raw).matches(".*[.][0-9]{3}");
        var stored = LocalDateTime.parse(raw.replace(' ', 'T'));
        assertThat(saved.getCreatedAt()).isEqualTo(stored);
        reload();

        assertThat(orders.existsByPoNumber(code)).isTrue();
        var loaded = orders.findByPoNumber(code).orElseThrow();
        assertThat(loaded.getPurchaseOrderId()).isEqualTo(id);
        assertThat(loaded.getCreatedAt()).isEqualTo(stored);
        assertThat(loaded.getOrderedAt()).isEqualTo(date);
        assertThat(loaded.getStatus()).isEqualTo(PurchaseOrderStatus.OPEN);
        assertThat(loaded.getSupplier().getSupplierId()).isEqualTo(supplier.getSupplierId());
        assertThat(loaded.getCreatedByUserId()).isEqualTo(creatorId);
        assertThat(loaded.isSimulated()).isTrue();
        assertThat(orders.findById(id)).contains(loaded);
    }

    @Test
    void rejectsDuplicateNumber() {
        saveOrder(code);
        assertThatThrownBy(() -> saveOrder(" " + code + " "))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_purchase_order_number");
    }

    @ParameterizedTest
    @ValueSource(strings = {"supplier", "creator"})
    void enforcesReferences(String missing) {
        long supplierId = missing.equals("supplier") ? 0L : supplier.getSupplierId();
        long userId = missing.equals("creator") ? 0L : creatorId;
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO purchase_order (po_number, supplier_id, created_by_user_id, status, ordered_at, is_simulated)
                VALUES (?, ?, ?, 'OPEN', ?, 1)
                """, code, supplierId, userId, date))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("fk_purchase_order_" + missing);
    }

    @ParameterizedTest
    @ValueSource(strings = {"open", "CLOSED", "OPEN "})
    void rejectsNonCanonicalStatus(String status) {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO purchase_order (po_number, supplier_id, created_by_user_id, status, ordered_at, is_simulated)
                VALUES (?, ?, ?, ?, ?, 1)
                """, code, supplier.getSupplierId(), creatorId, status, date))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("chk_purchase_order_status");
    }

    @Test
    void exposesOrderedUniqueKeysForFutureCompositeReferences() {
        assertThat(uniqueColumns("purchase_order", "uq_purchase_order_id_supplier"))
                .isEqualTo("purchase_order_id,supplier_id");
        assertThat(uniqueColumns("purchase_order_line", "uq_po_line_id_order"))
                .isEqualTo("po_line_id,purchase_order_id");
    }

    private String uniqueColumns(String table, String index) {
        return jdbc.queryForObject("""
                SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index)
                FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ? AND non_unique = 0
                """, String.class, table, index);
    }
}
