package com.resolveai.incident.detection;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.resolveai.incident.detection.ProcurementDiscrepancyAssessment.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
@Transactional
class ProcurementDiscrepancyIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ProcurementDiscrepancyDetectionService service;
    @Autowired PlatformTransactionManager manager;
    private final String code = UUID.randomUUID().toString();
    private long user, supplier, order, line;

    private long last() {
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    @BeforeEach
    void prepare() {
        jdbc.update("INSERT INTO app_user(username,password_hash,display_name,active) VALUES (?,?,'Fixture',1)",
                code, UUID.randomUUID().toString());
        user = last();
        jdbc.update("INSERT INTO supplier(supplier_code,name,active,is_simulated) VALUES (?,'Fixture',1,1)", code);
        supplier = last();
        jdbc.update("""
                INSERT INTO purchase_order(po_number,supplier_id,created_by_user_id,status,ordered_at,is_simulated)
                VALUES (?,?,?,'OPEN','2026-01-01',1)
                """, code, supplier, user);
        order = last();
        line = addLine(1);
    }

    private long addLine(int number) {
        String product = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO product(product_code,description,unit_of_measure,active,is_simulated)
                VALUES (?,'Fixture','EA',1,1)
                """, product);
        jdbc.update("""
                INSERT INTO purchase_order_line(purchase_order_id,line_number,product_id,product_code,
                  description,ordered_quantity,unit_of_measure) VALUES (?,?,?,?,'Fixture',1000,'EA')
                """, order, number, last(), product);
        return last();
    }

    private long receipt(int quantity, Long duplicate, Long prior) {
        jdbc.update("""
                INSERT INTO goods_receipt_note(supplier_id,purchase_order_id,source_grn_number,document_revision,
                    receipt_date,document_status,supersedes_grn_id,duplicate_of_grn_id,is_simulated,
                    source_reference,recorded_by_user_id)
                VALUES (?,?,?,1,'2026-01-02','POSTED',?,?,1,'Fixture',?)
                """, supplier, order, UUID.randomUUID().toString(), prior, duplicate, user);
        long id = last();
        jdbc.update("""
                INSERT INTO goods_receipt_line(grn_id,purchase_order_id,po_line_id,received_quantity,line_status)
                VALUES (?,?,?,?,?)
                """, id, order, line, quantity, quantity == 0 ? "REJECTED" : "POSTED");
        return id;
    }

    private long statement(String type, int rev, int amount, Long prior, boolean simulated) {
        jdbc.update("""
                INSERT INTO supplier_confirmation(purchase_order_id,supplier_id,po_line_id,supplier_reference,
                    document_revision,confirmation_type,confirmed_quantity,promised_at,is_simulated,
                    source_reference,supersedes_confirmation_id)
                VALUES (?,?,?,?,?,?,?,'2020-01-01 00:00:00.123',?,'Fixture',?)
                """, order, supplier, line, code, rev, type, amount, simulated, prior);
        return last();
    }

    private Result detect() {
        return service.detect(order, line).lines().getFirst();
    }

    private List<Integer> counts() {
        return List.of("business_case", "delivery_incident", "audit_event", "evidence_reference",
                "warehouse_receipt_review").stream()
                .map(table -> jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).toList();
    }

    @Test
    void sharedTransactionAndNoSideEffects() {
        statement("DELIVERY_CLAIM", 1, 1000, null, true);
        receipt(700, null, null);
        var before = counts();
        var partial = detect();
        assertThat(partial.findings()).containsExactly(Finding.PARTIAL_DELIVERY);
        assertThat(partial.outstanding().orElseThrow()).isEqualByComparingTo("300");
        assertThat(partial.timing()).isEqualTo(Timing.NO_APPLICABLE_COMMITMENT);
        receipt(300, null, null);
        var full = detect();
        assertThat(full.position()).isEqualTo(Position.FULLY_RECEIVED);
        assertThat(full.comparison()).isEqualTo(Comparison.CLAIM_MATCHES_RECEIPT);
        assertThat(full.findings()).isEmpty();
        assertThat(counts()).isEqualTo(before);
    }

    @Test
    void linkedCorrection() {
        var first = statement("DELIVERY_CLAIM", 1, 1000, null, true);
        var next = statement("DELIVERY_CLAIM", 4, 700, first, true);
        receipt(700, null, null);
        var r = detect();
        assertThat(r.comparison()).isEqualTo(Comparison.CLAIM_MATCHES_RECEIPT);
        assertThat(r.source().claims().effective().orElseThrow().id()).isEqualTo(next);
    }

    @Test
    void unlinkedIsAmbiguous() {
        statement("DELIVERY_CLAIM", 1, 1000, null, true);
        statement("DELIVERY_CLAIM", 2, 700, null, true);
        receipt(700, null, null);
        assertThat(detect().comparison()).isEqualTo(Comparison.AMBIGUOUS_CLAIMS);
    }

    @Test
    void invalidSimulationCannotSupportMismatch() {
        statement("DELIVERY_CLAIM", 1, 1000, null, false);
        receipt(700, null, null);
        assertThat(detect().comparison()).isEqualTo(Comparison.AMBIGUOUS_CLAIMS);
        assertThat(detect().position()).isEqualTo(Position.PARTIALLY_RECEIVED);
    }

    @Test
    void commitmentUtc() {
        statement("DELIVERY_COMMITMENT", 1, 1000, null, true);
        receipt(700, null, null);
        var r = detect();
        assertThat(r.source().commitments().effective().orElseThrow().promisedAt())
                .isEqualTo(Instant.parse("2020-01-01T00:00:00.123Z"));
        assertThat(r.findings()).containsExactly(Finding.POTENTIAL_DELAY);
    }

    @Test
    void missingVersusZero() {
        assertThat(detect().position()).isEqualTo(Position.UNDETERMINED);
        receipt(0, null, null);
        assertThat(detect().position()).isEqualTo(Position.NO_ELIGIBLE_RECEIPT);
    }

    @Test
    void missingOtherLineBlocksProjection() {
        receipt(700, null, null);
        addLine(2);
        assertThat(detect().position()).isEqualTo(Position.UNDETERMINED);
    }

    @Test
    void duplicateAndUnreviewedCorrection() {
        var original = receipt(700, null, null);
        receipt(700, original, null);
        assertThat(detect().outstanding().orElseThrow()).isEqualByComparingTo("300");
        receipt(800, null, original);
        assertThat(detect().position()).isEqualTo(Position.UNDETERMINED);
    }

    @Test
    void rejectWeakerIsolation() {
        var tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThatThrownBy(() -> tx.execute(status -> detect()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("repeatable-read");
    }

    @Test
    void independentSnapshotCannotReadUncommittedOrder() {
        var tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
        assertThatThrownBy(() -> tx.execute(status -> detect()))
                .isExactlyInstanceOf(IllegalArgumentException.class).hasMessage("Unknown order");
    }

    @AfterTransaction
    void rolledBack() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE po_number=?", Integer.class, code))
                .isZero();
    }
}
