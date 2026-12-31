package com.resolveai.procurement.assessment;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

/** Only current reads here. The first consistent read must follow serialization. */
@Service
public class IncidentSourceLocks {
    private record Header(long id, long creator) {}
    private final JdbcTemplate jdbc;

    public IncidentSourceLocks(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Set<Long> lock(long order, long line) {
        // The FK fixes one supplier per order. The secondary index ends in the clustered GRN id.
        var headers = jdbc.query("""
                SELECT grn_id,recorded_by_user_id FROM goods_receipt_note FORCE INDEX (idx_grn_order_supplier)
                WHERE purchase_order_id=? ORDER BY supplier_id,grn_id FOR UPDATE
                """, (r, n) -> new Header(r.getLong(1), r.getLong(2)), order);
        var actors = new HashSet<Long>();
        headers.forEach(header -> actors.add(header.creator()));
        var suppliers = jdbc.queryForList("""
                SELECT supplier_id FROM purchase_order WHERE purchase_order_id=? FOR UPDATE
                """, Long.class, order);
        if (suppliers.isEmpty()) throw new IllegalArgumentException("Unknown order");
        jdbc.queryForObject("SELECT is_simulated FROM supplier WHERE supplier_id=? FOR SHARE",
                Boolean.class, suppliers.getFirst());
        var lines = jdbc.queryForList("""
                SELECT po_line_id FROM purchase_order_line FORCE INDEX (uq_po_line_order_number)
                WHERE purchase_order_id=? FOR SHARE
                """, Long.class, order);
        if (!lines.contains(line)) throw new IllegalArgumentException("Unknown order line");
        jdbc.queryForList("""
                SELECT p.is_simulated FROM purchase_order_line l JOIN product p ON p.product_id=l.product_id
                WHERE l.purchase_order_id=? FOR SHARE
                """, Boolean.class, order);
        jdbc.queryForList("""
                SELECT confirmed_quantity FROM supplier_confirmation FORCE INDEX (idx_confirmation_order_supplier)
                WHERE purchase_order_id=? FOR SHARE
                """, java.math.BigDecimal.class, order);
        for (var header : headers) {
            long id = header.id();
            jdbc.queryForList("""
                    SELECT received_quantity FROM goods_receipt_line FORCE INDEX (idx_grn_line_header_order)
                    WHERE grn_id=? FOR SHARE
                    """, java.math.BigDecimal.class, id);
            actors.addAll(jdbc.queryForList("""
                    SELECT reviewed_by_user_id FROM warehouse_receipt_review FORCE INDEX (uq_receipt_review_grn_revision)
                    WHERE grn_id=? FOR SHARE
                    """, Long.class, id));
        }
        if (actors.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new IllegalStateException("Missing warehouse attribution");
        }
        return Set.copyOf(actors);
    }
}
