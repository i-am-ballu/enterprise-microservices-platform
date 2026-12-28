package com.resolveai.incident.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Locale;

@Entity
@Table(name = "business_case")
public class BusinessCase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "business_case_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long businessCaseId;

    @Column(name = "case_number", nullable = false, length = 50, updatable = false)
    private String caseNumber;

    @Column(name = "title", nullable = false, length = 255, updatable = false)
    private String title;

    @Column(name = "created_by_user_id", nullable = false, updatable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long createdByUserId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 30)
    private BusinessCaseStatus status = BusinessCaseStatus.OPEN;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime createdAt;

    protected BusinessCase() {
    }

    public BusinessCase(String caseNumber, String title, Long createdByUserId) {
        if (createdByUserId == null || createdByUserId <= 0) {
            throw new IllegalArgumentException("A positive creator ID is required");
        }
        this.createdByUserId = createdByUserId;
        this.caseNumber = required(caseNumber == null ? null : caseNumber.toUpperCase(Locale.ROOT), "caseNumber", 50);
        this.title = required(title, "title", 255);
    }

    private static String required(String input, String field, int limit) {
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        String value = input.strip();
        if (value.codePointCount(0, value.length()) > limit) {
            throw new IllegalArgumentException(field + " exceeds " + limit + " characters");
        }
        return value;
    }

    public Long getBusinessCaseId() {
        return businessCaseId;
    }

    public String getCaseNumber() {
        return caseNumber;
    }

    public String getTitle() {
        return title;
    }

    public Long getCreatedByUserId() {
        return createdByUserId;
    }

    public BusinessCaseStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
