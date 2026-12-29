package com.resolveai.evidence;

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
@Table(name = "evidence_reference")
class EvidenceReference {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "evidence_reference_id", columnDefinition = "BIGINT UNSIGNED", nullable = false)
    private Long id;

    @Column(name = "delivery_incident_id", columnDefinition = "BIGINT UNSIGNED", nullable = false, updatable = false)
    private Long incidentId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "source_type", length = 40, nullable = false, updatable = false)
    private EvidenceSourceType sourceType;

    @Column(name = "source_record_id", length = 100, nullable = false, updatable = false)
    private String sourceRecordId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "evidence_role", length = 40, nullable = false, updatable = false)
    private EvidenceRole role;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "observed_at", columnDefinition = "DATETIME(3)", nullable = false,
            insertable = false, updatable = false)
    private LocalDateTime observedAt;

    @Column(name = "source_label", length = 255, nullable = false, updatable = false)
    private String sourceLabel;

    @Column(name = "is_simulated", nullable = false, updatable = false)
    private boolean simulated;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "validity_state", length = 30, nullable = false, updatable = false)
    private EvidenceValidityState validity;

    protected EvidenceReference() {}

    EvidenceReference(Long incidentId, EvidenceSourceType type, String sourceId, EvidenceRole role,
                      String label, Boolean simulated, EvidenceValidityState validity) {
        if (type == null || !type.supports(role) || simulated == null || validity == null) {
            throw new IllegalArgumentException("Invalid evidence classification or provenance");
        }
        if (label == null || label.isBlank() || label.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid evidence label");
        }
        String trimmed = label.strip();
        if (trimmed.codePointCount(0, trimmed.length()) > 255) {
            throw new IllegalArgumentException("Evidence label exceeds 255 characters");
        }
        this.incidentId = positive(incidentId);
        this.sourceType = type;
        this.sourceRecordId = canonical(sourceId);
        this.role = role;
        this.sourceLabel = trimmed;
        this.simulated = simulated;
        this.validity = validity;
    }

    static long positive(Long id) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("Positive identifier required");
        }
        return id;
    }

    static String canonical(String id) {
        if (id == null || !id.matches("[1-9][0-9]{0,18}")
                || (id.length() == 19 && id.compareTo(Long.toString(Long.MAX_VALUE)) > 0)) {
            throw new IllegalArgumentException("Canonical positive Long source ID required");
        }
        return id;
    }

    Long id() { return id; }
    Long incidentId() { return incidentId; }
    EvidenceSourceType sourceType() { return sourceType; }
    String sourceRecordId() { return sourceRecordId; }
    EvidenceRole role() { return role; }
    LocalDateTime observedAt() { return observedAt; }
    String sourceLabel() { return sourceLabel; }
    boolean simulated() { return simulated; }
    EvidenceValidityState validity() { return validity; }
}
