package com.resolveai.procurement.review;

import com.resolveai.audit.ReceiptReviewAuditLookup;
import com.resolveai.audit.ReceiptReviewAuditLookup.Attribution;
import com.resolveai.procurement.entity.GoodsReceiptDocumentStatus;
import com.resolveai.procurement.entity.GoodsReceiptLineStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static com.resolveai.procurement.review.ReceiptSnapshot.*;

/** Whole-order projections avoid lazy loading, locking reads and truncated history pages. */
@Repository
class ReceiptAssessmentReader {
    private final JdbcTemplate jdbc;
    private final ReceiptReviewAuditLookup audit;

    ReceiptAssessmentReader(JdbcTemplate jdbc, ReceiptReviewAuditLookup audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    private record Context(long supplier, boolean simulated, boolean supplierSimulated) {}

    Optional<ReceiptSnapshot> read(long order) {
        var contexts = jdbc.query("""
                SELECT p.supplier_id,p.is_simulated,s.is_simulated
                FROM purchase_order p JOIN supplier s ON s.supplier_id=p.supplier_id
                WHERE p.purchase_order_id=?
                """, (r, n) -> new Context(r.getLong(1), r.getBoolean(2), r.getBoolean(3)), order);
        if (contexts.isEmpty()) {
            return Optional.empty();
        }
        var context = contexts.getFirst();
        var items = jdbc.query("""
                SELECT l.po_line_id,l.product_id,l.unit_of_measure,l.ordered_quantity,p.is_simulated
                FROM purchase_order_line l JOIN product p ON p.product_id=l.product_id
                WHERE l.purchase_order_id=?
                """, (r, n) -> new Item(r.getLong(1), r.getLong(2), r.getString(3),
                r.getBigDecimal(4), r.getBoolean(5)), order);
        var headers = jdbc.query("""
                SELECT g.*, DENSE_RANK() OVER (ORDER BY source_grn_number) AS number_group
                FROM goods_receipt_note g WHERE g.purchase_order_id=?
                """, (r, n) -> new Header(new GoodsReceiptNoteView(r.getLong("grn_id"),
                r.getLong("supplier_id"), order, r.getBoolean("is_simulated"), r.getLong("recorded_by_user_id"),
                GoodsReceiptDocumentStatus.valueOf(r.getString("document_status")),
                r.getObject("supersedes_grn_id", Long.class), r.getObject("duplicate_of_grn_id", Long.class),
                r.getString("source_grn_number"), r.getInt("document_revision")),
                r.getObject("receipt_date", LocalDate.class), r.getObject("recorded_at", LocalDateTime.class),
                r.getString("source_reference"), r.getLong("number_group")), order);
        var entries = jdbc.query("""
                SELECT l.* FROM goods_receipt_line l LEFT JOIN goods_receipt_note g ON g.grn_id=l.grn_id
                WHERE l.purchase_order_id=? OR g.purchase_order_id=?
                """, (r, n) -> new Entry(r.getLong("grn_line_id"), r.getLong("grn_id"),
                r.getLong("purchase_order_id"), r.getLong("po_line_id"), r.getBigDecimal("received_quantity"),
                GoodsReceiptLineStatus.valueOf(r.getString("line_status")), r.getString("source_line_reference")),
                order, order);
        var reviews = jdbc.query("""
                SELECT r.* FROM warehouse_receipt_review r
                JOIN goods_receipt_note g ON g.grn_id=r.grn_id
                LEFT JOIN goods_receipt_note t ON t.grn_id=r.related_grn_id
                WHERE g.purchase_order_id=? OR t.purchase_order_id=?
                """, (r, n) -> new Review(r.getLong("grn_id"), new ReceiptAssessment.Decision(
                r.getLong("receipt_review_id"), r.getInt("review_revision"),
                WarehouseReviewOutcome.valueOf(r.getString("review_outcome")),
                WarehouseReviewReason.valueOf(r.getString("reason_code")), r.getObject("related_grn_id", Long.class)),
                r.getBoolean("is_simulated"), r.getLong("reviewed_by_user_id"),
                r.getObject("evidence_reference_id", Long.class), false), order, order);
        var verified = audit.corroborated(reviews.stream().map(ReceiptAssessmentReader::identity).toList());
        return Optional.of(new ReceiptSnapshot(order, context.supplier(), context.simulated(), context.supplierSimulated(),
                items, headers, entries, reviews.stream().map(r -> new Review(r.grn(), r.decision(), r.simulated(),
                r.actor(), r.evidence(), verified.contains(identity(r)))).toList()));
    }

    private static Attribution identity(Review review) {
        return new Attribution(review.decision().id(), review.grn(), review.actor());
    }
}
