package com.resolveai.procurement.repository;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProcurementParentUpdateIntegrationTest extends ProductionEvidenceTestSupport {
    private static final long MISSING = 1_000_000_000L;

    @Test
    void inventoryHistoryIndexStillProtectsProductOnUpdate() {
        var saved = stock("0", at);
        reload();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product WHERE product_id = ?", Long.class, MISSING))
                .isZero();
        expectConstraint(1452, "fk_inventory_snapshot_product", () -> jdbc.update(
                "UPDATE inventory_snapshot SET product_id = ? WHERE inventory_snapshot_id = ?",
                MISSING, saved.getInventorySnapshotId()));
    }

    @Test
    void requirementDeadlineIndexStillProtectsOrderLineOnUpdate() {
        var saved = demand("900", at);
        reload();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order_line WHERE po_line_id = ?",
                Long.class, MISSING)).isZero();
        expectConstraint(1452, "fk_production_requirement_po_line", () -> jdbc.update(
                "UPDATE production_requirement SET po_line_id = ? WHERE production_requirement_id = ?",
                MISSING, saved.getProductionRequirementId()));
    }
}
