package com.resolveai.procurement.review;

import com.resolveai.identity.service.UserInfo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.resolveai.identity.entity.RoleCode.WAREHOUSE_MANAGER;
import static com.resolveai.procurement.review.WarehouseReviewOutcome.*;
import static com.resolveai.procurement.review.WarehouseReviewReason.*;
import static org.assertj.core.api.Assertions.*;

final class WarehouseReviewFixtures {
    final JdbcTemplate jdbc;
    final String code = UUID.randomUUID().toString();
    final long actor, creator, order, subject, other, evidence;

    WarehouseReviewFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        creator = user();
        actor = manager();
        jdbc.update("INSERT INTO supplier(supplier_code,name,active,is_simulated) VALUES (?,'Fixture',1,1)", code);
        jdbc.update("""
                INSERT INTO purchase_order(po_number,supplier_id,created_by_user_id,status,ordered_at,is_simulated)
                SELECT ?,supplier_id,?,'OPEN','2026-01-01',1 FROM supplier WHERE supplier_code=?
                """, code, creator, code);
        order = last();
        subject = receipt("POSTED", null, null);
        other = receipt("ACCEPTED", null, null);
        jdbc.update("INSERT INTO business_case(case_number,title,created_by_user_id,status) VALUES (?,'Test',?,'OPEN')",
                code, creator);
        jdbc.update("""
                INSERT INTO delivery_incident(business_case_id,purchase_order_id,incident_type,status,priority)
                VALUES (?,?,'PARTIAL_DELIVERY','OPEN','UNASSESSED')
                """, last(), order);
        jdbc.update("""
                INSERT INTO evidence_reference(delivery_incident_id,source_type,source_record_id,evidence_role,
                    source_label,is_simulated,validity_state)
                VALUES (?,'GOODS_RECEIPT_NOTE',?,'RECEIPT_CONTEXT','Fixture',1,'CONFLICTING')
                """, last(), Long.toString(subject));
        evidence = last();
    }

    long user() {
        jdbc.update("INSERT INTO app_user(username,password_hash,display_name,active) VALUES (?,?,'Fixture',1)",
                uuid(), uuid());
        return last();
    }

    long manager() {
        long id = user();
        jdbc.update("INSERT INTO user_role(user_id,role_id) SELECT ?,role_id FROM `role` WHERE role_code='WAREHOUSE_MANAGER'", id);
        return id;
    }

    long receipt(String status, Long prior, Long canonical) {
        return receiptBy(status, prior, canonical, creator);
    }

    long receiptBy(String status, Long prior, Long canonical, long author) {
        jdbc.update("""
                INSERT INTO goods_receipt_note(supplier_id,purchase_order_id,source_grn_number,document_revision,
                    receipt_date,document_status,supersedes_grn_id,duplicate_of_grn_id,is_simulated,
                    source_reference,recorded_by_user_id)
                SELECT supplier_id,purchase_order_id,?,1,'2026-01-02',?,?,?,1,'Fixture',?
                FROM purchase_order WHERE purchase_order_id=?
                """, uuid(), status, prior, canonical, author, order);
        return last();
    }

    long last() {
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    static String uuid() {
        return UUID.randomUUID().toString();
    }

    static void login(long id) {
        var user = new UserInfo(id, "fixture", "Manager", true, Set.of(WAREHOUSE_MANAGER));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_WAREHOUSE_MANAGER"))));
    }

    static WarehouseReviewCommand confirm(long id, int revision, String request) {
        return new WarehouseReviewCommand(id, null, null, revision, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, request);
    }

    static final String INSERT = """
            INSERT INTO warehouse_receipt_review(grn_id,related_grn_id,evidence_reference_id,reviewed_by_user_id,
                review_revision,review_outcome,reason_code,request_id,is_simulated)
            VALUES (?,?,?,?,?,?,?,?,?)
            """;

    void linked(long reviewer) {
        jdbc.update(INSERT, subject, other, evidence, reviewer, 1, "UNRESOLVED","AMBIGUOUS_RECEIPT_LINES",uuid(),1);
    }

    static void rejects(int vendor, String constraint, Runnable action) {
        Throwable failure = catchThrowable(action::run);
        assertThat(failure).isNotNull();
        while (!(failure instanceof SQLException) && failure.getCause() != null) {
            failure = failure.getCause();
        }
        assertThat(failure).isInstanceOf(SQLException.class);
        var sql = (SQLException) failure;
        assertThat(sql.getErrorCode()).isEqualTo(vendor);
        assertThat(sql.getSQLState()).isEqualTo(vendor == 3819 ? "HY000" : "23000");
        assertThat(sql.getMessage()).containsPattern("\\b" + constraint + "\\b");
    }
}
