package com.resolveai.procurement.review;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.util.stream.Stream;

import static com.resolveai.procurement.review.WarehouseReviewFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

class WarehouseReviewIntegrityIntegrationTest extends WarehouseReviewTestSupport {
    enum Link {
        GRN("grn_id","goods_receipt_note","grn_id","grn","grn"),
        RELATED("related_grn_id","goods_receipt_note","grn_id","related_grn","related"),
        EVIDENCE("evidence_reference_id","evidence_reference","evidence_reference_id","evidence","evidence"),
        REVIEWER("reviewed_by_user_id","app_user","user_id","reviewer","reviewer");

        final String column, table, pk, fk, check;
        Link(String column, String table, String pk, String fk, String check) {
            this.column = column;
            this.table = table;
            this.pk = pk;
            this.fk = "fk_receipt_review_" + fk;
            this.check = "chk_receipt_review_" + check + "_positive";
        }
    }

    static Stream<Arguments> badLinks() {
        return Stream.of(Link.values()).flatMap(link -> Stream.of(0L, 1000000000L, Long.MAX_VALUE)
                .flatMap(id -> Stream.of(true, false).map(update -> Arguments.of(link, id, update))));
    }

    @ParameterizedTest
    @MethodSource("badLinks")
    void invalidParent(Link link, long id, boolean update) {
        assertThat(count("SELECT COUNT(*) FROM " + link.table + " WHERE " + link.pk + "=?", id)).isZero();
        Object[] args = {f.subject, f.other, f.evidence, f.actor, 1, "UNRESOLVED","AMBIGUOUS_RECEIPT_LINES",uuid(),1};
        args[link.ordinal()] = id;
        if (update) {
            f.linked(f.actor);
        }
        rejects(id == 0 ? 3819 : 1452, id == 0 ? link.check : link.fk, () -> {
            if (update) {
                jdbc.update("UPDATE warehouse_receipt_review SET " + link.column + "=? WHERE grn_id=?", id, f.subject);
            } else {
                jdbc.update(INSERT, args);
            }
        });
    }

    @ParameterizedTest
    @EnumSource(Link.class)
    void parentKeyRestricted(Link link) {
        long reviewer = f.user();
        f.linked(reviewer);
        long id = switch (link) {
            case GRN -> f.subject;
            case RELATED -> f.other;
            case REVIEWER -> reviewer;
            case EVIDENCE -> f.evidence;
        };
        assertThat(count("SELECT COUNT(*) FROM " + link.table + " WHERE " + link.pk + "=?", Long.MAX_VALUE)).isZero();
        rejects(1451, link.fk, () -> jdbc.update("UPDATE " + link.table + " SET " + link.pk + "=? WHERE "
                + link.pk + "=?", Long.MAX_VALUE, id));
    }

    @ParameterizedTest
    @CsvSource({"confirmed_receipt,RECEIPT_VERIFIED,outcome","CONFIRMED_RECEIPT,receipt_verified,reason",
            "CONFIRMED_RECEIPT,DUPLICATE_DOCUMENT,outcome_reason","CONFIRMED_DUPLICATE,DUPLICATE_DOCUMENT,related_scope",
            "CONFIRMED_REPLACEMENT,CORRECTION_VERIFIED,related_scope","REJECTED_CORRECTION,CORRECTION_REJECTED,related_scope"})
    void controlledCodes(String outcome, String reason, String check) {
        rejects(3819, "chk_receipt_review_" + check, () ->
                jdbc.update(INSERT, f.subject, null, null, f.actor, 1, outcome, reason, uuid(), 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"00000000-0000-0000-0000-000000000000","a-b-c-d-e",
            "ABCDEF01-abcd-1234-abcd-123456789abc","abcdef01-abcd-1234-abcd-123456789abg"})
    void strictRequest(String request) {
        rejects(3819, "chk_receipt_review_request", () -> jdbc.update(INSERT, f.subject, null, null, f.actor,
                1, "CONFIRMED_RECEIPT","RECEIPT_VERIFIED",request,1));
    }

    @Test
    void uniqueRequestAndRevision() {
        String request = uuid();
        jdbc.update(INSERT, f.subject, null, null, f.actor, 1, "CONFIRMED_RECEIPT","RECEIPT_VERIFIED",request,1);
        rejects(1062, "uq_receipt_review_request", () -> jdbc.update(INSERT, f.other, null, null, f.actor, 1,
                "CONFIRMED_RECEIPT","RECEIPT_VERIFIED",request,1));
        rejects(1062, "uq_receipt_review_grn_revision", () -> jdbc.update(INSERT, f.subject, null, null, f.actor, 1,
                "CONFIRMED_RECEIPT","RECEIPT_VERIFIED",uuid(),1));
    }

    @Test
    void revisionBooleanAndDistinct() {
        rejects(3819, "chk_receipt_review_revision", () -> jdbc.update(INSERT, f.subject, null, null, f.actor, 0,
                "CONFIRMED_RECEIPT","RECEIPT_VERIFIED",uuid(),1));
        rejects(3819, "chk_receipt_review_simulated", () -> jdbc.update(INSERT, f.subject, null, null, f.actor, 1,
                "CONFIRMED_RECEIPT","RECEIPT_VERIFIED",uuid(),2));
        rejects(3819, "chk_receipt_review_distinct_grns", () -> jdbc.update(INSERT, f.subject, f.subject, null, f.actor, 1,
                "UNRESOLVED","AMBIGUOUS_RECEIPT_LINES",uuid(),1));
    }

    @Test
    void exactIndexesAndConstraints() {
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(index_name,':',non_unique,':',GROUP_CONCAT(column_name ORDER BY seq_in_index))
                FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='warehouse_receipt_review'
                GROUP BY index_name,non_unique
                """, String.class)).containsExactlyInAnyOrder("PRIMARY:0:receipt_review_id",
                "uq_receipt_review_grn_revision:0:grn_id,review_revision","uq_receipt_review_request:0:request_id",
                "idx_receipt_review_related:1:related_grn_id","idx_receipt_review_evidence:1:evidence_reference_id",
                "idx_receipt_review_reviewer_time:1:reviewed_by_user_id,reviewed_at,receipt_review_id");
        assertThat(count("""
                SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE()
                AND table_name='warehouse_receipt_review' AND delete_rule='RESTRICT' AND update_rule='RESTRICT'
                """)).isEqualTo(4);
        assertThat(count("""
                SELECT COUNT(*) FROM information_schema.table_constraints WHERE table_schema=DATABASE()
                AND table_name='warehouse_receipt_review' AND constraint_type='CHECK' AND enforced='YES'
                """)).isEqualTo(12);
    }
}
