package com.resolveai.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Entity
@Immutable
@Table(name = "audit_event")
public class AuditEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_event_id", columnDefinition = "BIGINT UNSIGNED", nullable = false)
    private Long auditEventId;

    @Column(name = "business_case_id", columnDefinition = "BIGINT UNSIGNED")
    private Long businessCaseId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "actor_type", length = 20, nullable = false)
    private AuditActorType actorType;

    @Column(name = "actor_user_id", columnDefinition = "BIGINT UNSIGNED")
    private Long actorUserId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "action_type", length = 80, nullable = false)
    private AuditAction action;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "entity_type", length = 64, nullable = false)
    private AuditEntityType entityType;

    @Column(name = "entity_id", columnDefinition = "BIGINT UNSIGNED", nullable = false)
    private Long entityId;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "occurred_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime occurredAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "outcome", length = 20, nullable = false)
    private AuditOutcome outcome;

    @Column(name = "correlation_id", length = 64, nullable = false)
    private String correlationId;

    @Column(name = "source_reference", length = 255)
    private String sourceReference;

    @Column(name = "details", columnDefinition = "TEXT")
    private String details;

    protected AuditEvent() {}

    AuditEvent(AuditEventCommand command) {
        if (command == null || command.actorType() == null || command.action() == null
                || command.correlationId() == null) {
            throw new IllegalArgumentException("Actor, action and correlation are required");
        }
        actorType = command.actorType();
        actorUserId = command.actorUserId();
        if ((actorType == AuditActorType.USER) != (actorUserId != null)) {
            throw new IllegalArgumentException("Only a user event requires an actor ID");
        }
        if (actorUserId != null) {
            positive(actorUserId);
        }
        businessCaseId = command.businessCaseId();
        if (businessCaseId != null) {
            positive(businessCaseId);
        }
        action = command.action();
        entityType = action.subject();
        entityId = positive(command.entityId());
        if (businessCaseId != null && entityType == AuditEntityType.BUSINESS_CASE && !entityId.equals(businessCaseId)) {
            throw new IllegalArgumentException("Case event must identify its case");
        }
        outcome = switch (action) {
            case INVOICE_REQUEST_DENIED, INVOICE_REVIEW_DENIED -> AuditOutcome.DENIED;
            default -> AuditOutcome.SUCCESS;
        };
        correlationId = command.correlationId().toString();
        if (command.source() != null) {
            var source = command.source();
            if (source.type() == null) {
                throw new IllegalArgumentException("Source type is required");
            }
            sourceReference = bounded(source.type().name() + ":" + positive(source.id()), 255);
        }
        if (command.detail() != null) {
            details = bounded("reason=" + command.detail().name(), 128);
        }
    }

    private static Long positive(Long id) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("A positive audit reference is required");
        }
        return id;
    }

    private static String bounded(String value, int maximum) {
        if (value.length() > maximum) {
            throw new IllegalArgumentException("Audit context exceeds its limit");
        }
        return value;
    }

    public Long getAuditEventId() { return auditEventId; }
    public Long getBusinessCaseId() { return businessCaseId; }
    public AuditActorType getActorType() { return actorType; }
    public Long getActorUserId() { return actorUserId; }
    public AuditAction getAction() { return action; }
    public AuditEntityType getEntityType() { return entityType; }
    public Long getEntityId() { return entityId; }
    public LocalDateTime getOccurredAt() { return occurredAt; }
    public AuditOutcome getOutcome() { return outcome; }
    public String getCorrelationId() { return correlationId; }
    public String getSourceReference() { return sourceReference; }
    public String getDetails() { return details; }
}
