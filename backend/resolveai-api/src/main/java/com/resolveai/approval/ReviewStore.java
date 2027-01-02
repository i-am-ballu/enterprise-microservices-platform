package com.resolveai.approval;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import tools.jackson.databind.json.JsonMapper;
import com.resolveai.procurement.assessment.InvoiceReconciliation.Basis;
import static com.resolveai.approval.ReviewPolicy.State;

@Repository
class ReviewStore {
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper = new JsonMapper();
    ReviewStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    record Row(long id, long invoice, long incident, long parent, long requester, long order, long line, State status) {}

    private static final String ASSIGNED = """
            SELECT r.invoice_review_id,r.procurement_invoice_id,r.delivery_incident_id,
                   r.business_case_id,r.requested_by_user_id,r.purchase_order_id,r.po_line_id,r.review_status
            FROM invoice_review r JOIN approval_assignment a ON a.invoice_review_id=r.invoice_review_id
            JOIN delivery_incident i ON i.delivery_incident_id=r.delivery_incident_id
              AND i.business_case_id=r.business_case_id AND i.purchase_order_id=r.purchase_order_id
              AND i.po_line_id=r.po_line_id AND i.incident_type='PARTIAL_DELIVERY'
            JOIN business_case b ON b.business_case_id=r.business_case_id AND b.created_by_user_id=r.requested_by_user_id
            WHERE a.user_id=? AND a.active=1 AND a.permission_code='REVIEW_INVOICE'
              AND a.assigned_by_user_id=r.requested_by_user_id AND a.user_id<>r.requested_by_user_id
              AND a.assigned_at<=UTC_TIMESTAMP(3) AND (a.valid_until IS NULL OR a.valid_until>UTC_TIMESTAMP(3))
            """;

    List<Row> assigned(long actor, Long id, boolean lock, long after) {
        String where = id == null ? " AND r.invoice_review_id>? ORDER BY r.invoice_review_id LIMIT 51"
                : " AND r.invoice_review_id=?" + (lock ? " FOR UPDATE OF r FOR SHARE OF a,i,b" : "");
        return jdbc.query(ASSIGNED + where, (r,i) -> new Row(r.getLong(1), r.getLong(2), r.getLong(3),
                r.getLong(4), r.getLong(5), r.getLong(6), r.getLong(7), State.valueOf(r.getString(8))), actor, id == null ? after : id);
    }

    List<Row> existing(long invoice) {
        return jdbc.query("""
                SELECT invoice_review_id,delivery_incident_id,business_case_id,requested_by_user_id,purchase_order_id,po_line_id,review_status
                FROM invoice_review WHERE procurement_invoice_id=?
                """, (r,i) -> new Row(r.getLong(1), invoice, r.getLong(2), r.getLong(3),
                r.getLong(4), r.getLong(5), r.getLong(6), State.valueOf(r.getString(7))), invoice);
    }

    long create(long invoice, long incident, long parent, long actor, long reviewer, long order, long line, String evidence) {
        one(jdbc.update("""
                INSERT INTO invoice_review(procurement_invoice_id,delivery_incident_id,business_case_id,
                  requested_by_user_id,purchase_order_id,po_line_id,requested_action,review_status,request_evidence)
                VALUES (?,?,?,?,?,?,'REQUEST_FINANCE_REVIEW','PENDING_REVIEW',?)
                """, invoice, incident, parent, actor, order, line, evidence));
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        one(jdbc.update("""
                INSERT INTO approval_assignment(invoice_review_id,user_id,assigned_by_user_id,permission_code,active)
                VALUES (?,?,?,'REVIEW_INVOICE',1)
                """, id, reviewer, actor));
        return id;
    }

    void advance(Row row, long actor, State next) {
        one(jdbc.update("""
                UPDATE invoice_review r SET review_status=?, updated_at=UTC_TIMESTAMP(3),
                    closed_at=IF(?='UNDER_REVIEW',NULL,UTC_TIMESTAMP(3))
                WHERE invoice_review_id=? AND review_status=? AND EXISTS (
                    SELECT 1 FROM approval_assignment a WHERE a.invoice_review_id=r.invoice_review_id
                    AND a.active=1 AND a.user_id=? AND (a.valid_until IS NULL OR a.valid_until>UTC_TIMESTAMP(3)))
                """, next.name(), next.name(), row.id(), row.status().name(), actor));
    }

    void append(Row row, long actor, State next, String reason, String evidence, long event) {
        one(jdbc.update("""
                INSERT INTO invoice_review_decision(invoice_review_id,actor_user_id,from_status,to_status,
                    decision_note,evidence_snapshot,audit_event_id) VALUES (?,?,?,?,?,?,?)
                """, row.id(), actor, row.status().name(), next.name(), reason, evidence, event));
    }

    List<InvoiceReviews.History> history(long id) {
        return jdbc.query("""
                SELECT from_status,to_status,decision_note,decided_at,audit_event_id,evidence_snapshot FROM invoice_review_decision
                WHERE invoice_review_id=? ORDER BY invoice_review_decision_id
                """, (r,i) -> new InvoiceReviews.History(r.getString(1), r.getString(2), r.getString(3),
                r.getObject(4, java.time.LocalDateTime.class).toInstant(java.time.ZoneOffset.UTC), r.getString(5),
                mapper.readValue(r.getString(6), Basis.class)), id);
    }

    private static void one(int count) {
        if (count != 1) throw new ReviewPolicy.Conflict();
    }
}
