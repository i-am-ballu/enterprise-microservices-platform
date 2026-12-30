package com.resolveai.procurement.review;

import jakarta.persistence.*;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Entity
@Immutable
@Table(name = "warehouse_receipt_review")
class WarehouseReceiptReview {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "receipt_review_id", columnDefinition = "BIGINT UNSIGNED")
    private Long id;

    @Column(name = "grn_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private long grnId;

    @Column(name = "related_grn_id", columnDefinition = "BIGINT UNSIGNED")
    private Long relatedGrnId;

    @Column(name = "evidence_reference_id", columnDefinition = "BIGINT UNSIGNED")
    private Long evidenceReferenceId;

    @Column(name = "reviewed_by_user_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private long reviewer;

    @Column(name = "review_revision", nullable = false)
    private int revision;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "review_outcome", nullable = false, length = 40)
    private WarehouseReviewOutcome outcome;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "reason_code", nullable = false, length = 50)
    private WarehouseReviewReason reason;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "request_id", nullable = false, length = 36)
    private String requestId;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "reviewed_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime reviewedAt;

    @Column(name = "is_simulated", nullable = false, columnDefinition = "BOOLEAN")
    private boolean simulated;

    protected WarehouseReceiptReview() {}

    WarehouseReceiptReview(WarehouseReviewCommand command, long actor, boolean simulated) {
        if (actor <= 0 || command == null) {
            throw new IllegalArgumentException("Reviewer and decision required");
        }
        grnId = command.grnId();
        relatedGrnId = command.relatedGrnId();
        evidenceReferenceId = command.evidenceReferenceId();
        revision = command.expectedRevision() + 1;
        outcome = command.outcome();
        reason = command.reason();
        requestId = command.requestId();
        reviewer = actor;
        this.simulated = simulated;
    }

    boolean matches(WarehouseReviewCommand command, long actor, boolean simulation) {
        return actor == reviewer && simulation == simulated && command.equals(new WarehouseReviewCommand(
                grnId, relatedGrnId, evidenceReferenceId, revision - 1, outcome, reason, requestId));
    }

    Long id() { return id; }
    int revision() { return revision; }
    LocalDateTime reviewedAt() { return reviewedAt; }
    WarehouseReviewOutcome outcome() { return outcome; }
}
