package com.resolveai.procurement.review;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;

import static com.resolveai.procurement.review.WarehouseReviewFixtures.*;
import static com.resolveai.procurement.review.WarehouseReviewOutcome.*;
import static com.resolveai.procurement.review.WarehouseReviewReason.*;
import static org.assertj.core.api.Assertions.*;

class WarehouseReviewFoundationIntegrationTest extends WarehouseReviewTestSupport {
    @Test
    void generatedTimestampAndReplayPreserveOneAudit() {
        var command = confirm(f.subject, 0, uuid());
        long id = recorder.recordMandatory(command);
        var generated = reviews.findById(id).orElseThrow();
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        String stored = jdbc.queryForObject("""
                SELECT CAST(reviewed_at AS CHAR) FROM warehouse_receipt_review WHERE receipt_review_id=?
                """, String.class, id);
        assertThat(stored).matches(".*[.][0-9]{3}");
        var raw = LocalDateTime.parse(stored.replace(' ', 'T'));
        assertThat(generated.reviewedAt()).isEqualTo(raw);
        em.clear();
        assertThat(reviews.findById(id).orElseThrow().reviewedAt()).isEqualTo(raw);
        assertThat(recorder.recordMandatory(command)).isEqualTo(id);
        assertThat(count("SELECT COUNT(*) FROM warehouse_receipt_review WHERE grn_id=?", f.subject)).isOne();
        assertThat(count("""
                SELECT COUNT(*) FROM audit_event WHERE actor_type='USER' AND actor_user_id=? AND outcome='SUCCESS'
                AND action_type='RECEIPT_CONFLICT_REVIEWED' AND entity_type='GOODS_RECEIPT_NOTE'
                AND entity_id=? AND source_reference=?
                """, f.actor, f.subject, "WAREHOUSE_RECEIPT_REVIEW:" + id)).isOne();
    }

    @Test
    void reassessmentKeepsOriginalAndOldReplay() {
        var first = new WarehouseReviewCommand(f.subject, null, null, 0, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, uuid());
        long original = recorder.recordMandatory(first);
        recorder.recordMandatory(confirm(f.subject, 1, uuid()));
        assertThat(recorder.recordMandatory(first)).isEqualTo(original);
        assertThat(reviews.findHistoryByGrnId(f.subject, 0, 2)).extracting(WarehouseReceiptReview::outcome)
                .containsExactly(UNRESOLVED, CONFIRMED_RECEIPT);
        assertThat(reviews.findByReviewerId(f.actor, 1, 1)).hasSize(1);
        assertThat(reviews.findByGrnIdAndReviewRevision(f.subject, 1).orElseThrow().id()).isEqualTo(original);
        assertThat(count("SELECT COUNT(*) FROM audit_event WHERE actor_user_id=?", f.actor)).isEqualTo(2);
    }

    @Test
    void nullableLinksAreIndependent() {
        f.linked(f.actor);
        jdbc.update(INSERT, f.subject, null, f.evidence, f.actor, 2, "UNRESOLVED","AMBIGUOUS_RECEIPT_LINES",uuid(),1);
        assertThat(reviews.findByEvidenceReferenceId(f.evidence, 0, 10)).hasSize(2);
        assertThat(reviews.findByRelatedGrnId(f.other, 0, 10)).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED_DUPLICATE,DUPLICATE_DOCUMENT,POSTED",
            "CONFIRMED_REPLACEMENT,CORRECTION_VERIFIED,ACCEPTED",
            "REJECTED_CORRECTION,CORRECTION_REJECTED,REJECTED",
            "INSUFFICIENT_EVIDENCE,MISSING_REQUIRED_EVIDENCE,POSTED",
            "UNRESOLVED,CONFLICTING_RECEIPT_DETAILS,POSTED"})
    void preservesSources(WarehouseReviewOutcome outcome, WarehouseReviewReason reason, String status) {
        long id = f.receipt(status, outcome == CONFIRMED_REPLACEMENT ? f.subject : null,
                outcome == CONFIRMED_DUPLICATE ? f.subject : null);
        var command = new WarehouseReviewCommand(id, f.subject, null, 0, outcome, reason, uuid());
        assertThat(recorder.recordMandatory(command)).isPositive();
        assertThat(count("SELECT COUNT(*) FROM goods_receipt_note WHERE grn_id=? AND document_status='POSTED'",
                f.subject)).isOne();
        assertThat(count("SELECT COUNT(*) FROM goods_receipt_note WHERE grn_id=? AND document_status=?", id, status)).isOne();
        assertThat(count("SELECT COUNT(*) FROM goods_receipt_note WHERE supersedes_grn_id=?", f.subject))
                .isEqualTo(outcome == CONFIRMED_REPLACEMENT ? 1 : 0);
        assertThat(count("SELECT COUNT(*) FROM delivery_incident WHERE purchase_order_id=? AND status='OPEN'", f.order)).isOne();
        assertThat(count("SELECT COUNT(*) FROM evidence_reference WHERE evidence_reference_id=? AND validity_state='CONFLICTING'",
                f.evidence)).isOne();
    }

    @Test
    void duplicateCannotFormReverseEdge() {
        recorder.recordMandatory(new WarehouseReviewCommand(f.subject, f.other, null, 0,
                CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, uuid()));
        assertThatThrownBy(() -> recorder.recordMandatory(new WarehouseReviewCommand(f.other, f.subject, null, 0,
                CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, uuid()))).isInstanceOf(WarehouseReviewConflictException.class);
    }

    @Test
    void cannotRetargetDuplicate() {
        long third = f.receipt("ACCEPTED", null, null);
        recorder.recordMandatory(new WarehouseReviewCommand(f.subject, f.other, null, 0,
                CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, uuid()));
        assertThatThrownBy(() -> recorder.recordMandatory(new WarehouseReviewCommand(f.subject, third, null, 1,
                CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, uuid())))
                .isInstanceOf(WarehouseReviewConflictException.class).hasMessage("Conflicting canonical receipt");
    }

    @Test
    void selfReviewOnlyForVerifiedSimulation() {
        long id = f.receiptBy("POSTED", null, null, f.actor);
        assertThat(recorder.recordMandatory(confirm(id, 0, uuid()))).isPositive();
        jdbc.update("UPDATE goods_receipt_note SET is_simulated=0 WHERE grn_id=?", id);
        assertThatThrownBy(() -> recorder.recordMandatory(confirm(id, 1, uuid())))
                .isInstanceOf(WarehouseReviewConflictException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"actor","grn","revision","reason","stale"})
    void refusesConflicts(String change) {
        String key = uuid();
        recorder.recordMandatory(confirm(f.subject, 0, key));
        if (change.equals("actor")) {
            login(f.manager());
        }
        var attempt = switch (change) {
            case "grn" -> confirm(f.other, 0, key);
            case "revision" -> confirm(f.subject, 1, key);
            case "reason" -> new WarehouseReviewCommand(f.subject, null, null, 0, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, key);
            case "stale" -> confirm(f.subject, 0, uuid());
            default -> confirm(f.subject, 0, key);
        };
        assertThatThrownBy(() -> recorder.recordMandatory(attempt)).isInstanceOf(WarehouseReviewConflictException.class);
    }

    @Test
    void gapIsNotCurrentRevision() {
        jdbc.update(INSERT, f.subject, null, null, f.actor, 2, "CONFIRMED_RECEIPT","RECEIPT_VERIFIED",uuid(),1);
        assertThatThrownBy(() -> recorder.recordMandatory(confirm(f.subject, 2, uuid())))
                .isInstanceOf(WarehouseReviewConflictException.class);
    }

    @Test
    void unsupportedEvidence() {
        var linked = new WarehouseReviewCommand(f.subject, null, f.evidence, 0, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, uuid());
        assertThatIllegalArgumentException().isThrownBy(() -> recorder.recordMandatory(linked));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true,false})
    void rechecksIamDespiteAuthenticatedPrincipal(boolean deactivated) {
        if (deactivated) {
            jdbc.update("UPDATE app_user SET active=0 WHERE user_id=?", f.actor);
        } else {
            login(f.creator);
        }
        assertThatThrownBy(() -> recorder.recordMandatory(confirm(f.subject, 0, uuid())))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(count("SELECT COUNT(*) FROM warehouse_receipt_review WHERE grn_id=?", f.subject)).isZero();
    }
}
