package com.resolveai.procurement.review;

import com.resolveai.procurement.entity.GoodsReceiptDocumentStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;


import static com.resolveai.procurement.review.WarehouseReviewOutcome.*;

/** Current, locking reads on the JPA transaction connection, independent of any older MVCC snapshot. */
@Component
class WarehouseReviewLocks {
    private final JdbcTemplate jdbc;

    WarehouseReviewLocks(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    GoodsReceiptNoteView lock(long id) {
        return jdbc.query("""
                SELECT * FROM goods_receipt_note WHERE grn_id=? FOR UPDATE
                """, (r, n) -> new GoodsReceiptNoteView(id, r.getLong("supplier_id"),
                r.getLong("purchase_order_id"), r.getBoolean("is_simulated"), r.getLong("recorded_by_user_id"),
                GoodsReceiptDocumentStatus.valueOf(r.getString("document_status")),
                r.getObject("supersedes_grn_id", Long.class), r.getObject("duplicate_of_grn_id", Long.class),
                r.getString("source_grn_number"), r.getInt("document_revision")), id)
                .stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown receipt"));
    }

    void verifySimulation(GoodsReceiptNoteView receipt) {
        var contexts = jdbc.queryForList("""
                SELECT po.purchase_order_id FROM purchase_order po JOIN supplier s ON s.supplier_id=po.supplier_id
                WHERE po.purchase_order_id=? AND po.supplier_id=? AND po.is_simulated=? AND s.is_simulated=?
                FOR SHARE
                """, Long.class, receipt.order(), receipt.supplier(), receipt.simulated(), receipt.simulated());
        if (contexts.isEmpty()) {
            throw new WarehouseReviewConflictException("Unverified simulation context");
        }
    }

    void verifyRevision(long id, int expected) {
        jdbc.query("""
                SELECT review_revision FROM warehouse_receipt_review WHERE grn_id=?
                ORDER BY review_revision FOR UPDATE
                """, rows -> {
            int current = 0;
            while (rows.next()) {
                if (rows.getInt(1) != ++current) {
                    throw new WarehouseReviewConflictException("Incomplete review history");
                }
            }
            if (current != expected) {
                throw new WarehouseReviewConflictException("Stale review revision");
            }
            return current;
        }, id);
    }

    private boolean exists(String sql, Object... ids) {
        return !jdbc.queryForList(sql + " LIMIT 1 FOR SHARE", Long.class, ids).isEmpty();
    }

    // Only isolated decisions and direct links to an original are supported.
    void verifyScope(WarehouseReviewCommand c) {
        if (c.outcome() == UNRESOLVED || c.outcome() == INSUFFICIENT_EVIDENCE) {
            return;
        }
        if (exists("SELECT grn_id FROM goods_receipt_note WHERE supersedes_grn_id=?", c.grnId())) {
            throw new WarehouseReviewConflictException("Receipt has a successor");
        }
        if (c.outcome() == CONFIRMED_RECEIPT) {
            if (exists("SELECT receipt_review_id FROM warehouse_receipt_review WHERE grn_id=? "
                    + "AND review_outcome='CONFIRMED_DUPLICATE'", c.grnId())) {
                throw new WarehouseReviewConflictException("Duplicate reversal requires further review");
            }
            return;
        }
        if (c.outcome() == CONFIRMED_DUPLICATE && exists("""
                SELECT receipt_review_id FROM warehouse_receipt_review
                WHERE grn_id=? AND review_outcome='CONFIRMED_DUPLICATE' AND related_grn_id<>?
                """, c.grnId(), c.relatedGrnId())) {
            throw new WarehouseReviewConflictException("Conflicting canonical receipt");
        }
        if (exists("SELECT grn_id FROM goods_receipt_note WHERE duplicate_of_grn_id=?", c.grnId())
                || exists("SELECT receipt_review_id FROM warehouse_receipt_review WHERE related_grn_id=? "
                        + "AND review_outcome IN ('CONFIRMED_DUPLICATE','CONFIRMED_REPLACEMENT')", c.grnId())
                || exists("SELECT receipt_review_id FROM warehouse_receipt_review WHERE grn_id=? "
                        + "AND review_outcome='CONFIRMED_DUPLICATE'", c.relatedGrnId())
                || (c.outcome() != CONFIRMED_REPLACEMENT
                    && exists("SELECT grn_id FROM goods_receipt_note WHERE supersedes_grn_id=?", c.relatedGrnId()))) {
            throw new WarehouseReviewConflictException("Unsupported receipt graph");
        }
    }
}
