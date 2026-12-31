package com.resolveai.procurement.review;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static com.resolveai.procurement.review.ReceiptAssessment.Status.*;
import static com.resolveai.procurement.review.WarehouseReviewFixtures.*;
import static org.assertj.core.api.Assertions.*;

class ReceiptAssessmentIntegrationTest extends WarehouseReviewTestSupport {
    @Autowired ReceiptAssessmentService service;
    @Autowired PlatformTransactionManager manager;
    long line;

    @BeforeEach
    void addLine() {
        jdbc.update("""
                INSERT INTO product(product_code,description,unit_of_measure,active,is_simulated)
                VALUES (?,'Fixture','EA',1,1)
                """, f.code);
        jdbc.update("""
                INSERT INTO purchase_order_line(purchase_order_id,line_number,product_id,product_code,
                  description,ordered_quantity,unit_of_measure) VALUES (?,1,?,?,'Fixture',1000,'EA')
                """, f.order, f.last(), f.code);
        line = f.last();
    }

    private void receipt(long grn, int amount, String status) {
        jdbc.update("""
                INSERT INTO goods_receipt_line(grn_id,purchase_order_id,po_line_id,received_quantity,line_status)
                VALUES (?,?,?,?,?)
                """, grn, f.order, line, amount, status);
    }

    private void total(String expected) {
        var result = service.assess(f.order, null);
        assertThat(result.status()).isEqualTo(DETERMINATE);
        assertThat(result.lines().getFirst().received().orElseThrow()).isEqualByComparingTo(expected);
        assertThat(service.assess(f.order, line)).isEqualTo(result);
    }

    @Test
    void persistedHistoryAndAuditRemainIntact() {
        receipt(f.subject, 700, "ACCEPTED");
        receipt(f.other, 300, "POSTED");
        var id = recorder.recordMandatory(confirm(f.subject, 0, uuid()));
        total("1000");
        assertThat(reviews.findById(id)).isPresent();
        assertThat(count("SELECT COUNT(*) FROM audit_event WHERE actor_user_id=?", f.actor)).isOne();
        assertThat(count("SELECT COUNT(*) FROM evidence_reference WHERE evidence_reference_id=?", f.evidence)).isOne();
        assertThat(count("SELECT COUNT(*) FROM goods_receipt_line WHERE purchase_order_id=?", f.order)).isEqualTo(2);
    }

    @Test
    void supplierClaimNeverCounts() {
        receipt(f.subject, 700, "POSTED");
        receipt(f.other, 0, "REJECTED");
        jdbc.update("""
                INSERT INTO supplier_confirmation(purchase_order_id,supplier_id,po_line_id,supplier_reference,
                    document_revision,confirmation_type,confirmed_quantity,is_simulated,source_reference)
                SELECT purchase_order_id,supplier_id,?,?,1,'DELIVERY_CLAIM',1000,1,'Fixture'
                FROM purchase_order WHERE purchase_order_id=?
                """, line, f.code, f.order);
        total("700");
    }

    @Test
    void invoiceNeverCounts() {
        receipt(f.subject, 700, "POSTED");
        receipt(f.other, 0, "CANCELLED");
        jdbc.update("""
                INSERT INTO procurement_invoice(supplier_invoice_number,supplier_id,purchase_order_id,
                    invoice_date,source_reference,is_simulated)
                SELECT ?,supplier_id,purchase_order_id,'2026-01-01','Fixture',1
                FROM purchase_order WHERE purchase_order_id=?
                """, f.code, f.order);
        jdbc.update("""
                INSERT INTO procurement_invoice_line(procurement_invoice_id,purchase_order_id,po_line_id,
                    invoiced_quantity) VALUES (?,?,?,1000)
                """, f.last(), f.order, line);
        total("700");
    }

    @Test
    void unauditedReviewIsNotAuthoritative() {
        receipt(f.subject, 700, "POSTED");
        receipt(f.other, 300, "ACCEPTED");
        jdbc.update(INSERT, f.subject, null, null, f.actor, 1, "CONFIRMED_RECEIPT", "RECEIPT_VERIFIED", uuid(), 1);
        assertThat(service.assess(f.order, line).status()).isEqualTo(REVIEW_REQUIRED);
    }

    @Test
    void incompleteSiblingDocumentIsVisibleInProjection() {
        receipt(f.subject, 700, "ACCEPTED");
        assertThat(service.assess(f.order, line).status()).isEqualTo(INSUFFICIENT_EVIDENCE);
    }

    @Test
    void linkedReplacementAndDuplicate() {
        receipt(f.subject, 700, "POSTED");
        receipt(f.other, 300, "ACCEPTED");
        long next = f.receipt("POSTED", f.subject, null);
        receipt(next, 800, "POSTED");
        receipt(f.receipt("POSTED", null, f.other), 300, "ACCEPTED");
        assertThat(service.assess(f.order, line).status()).isEqualTo(REVIEW_REQUIRED);
        recorder.recordMandatory(new WarehouseReviewCommand(next, f.subject, null, 0,
                WarehouseReviewOutcome.CONFIRMED_REPLACEMENT, WarehouseReviewReason.CORRECTION_VERIFIED, uuid()));
        total("1100");
    }

    @Test
    void weakerOuterTransactionCannotSilentlyParticipate() {
        var tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThatThrownBy(() -> tx.execute(status -> service.assess(f.order, null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("repeatable-read");
    }

    @Test
    void independentlyStartedReadCannotSeeUncommittedFixture() {
        var tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
        assertThatThrownBy(() -> tx.execute(status -> service.assess(f.order, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown order");
    }
}
