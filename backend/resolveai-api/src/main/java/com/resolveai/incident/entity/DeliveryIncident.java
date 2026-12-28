package com.resolveai.incident.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Entity
@Table(name = "delivery_incident")
public class DeliveryIncident {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "delivery_incident_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long deliveryIncidentId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "business_case_id", nullable = false, updatable = false)
    private BusinessCase businessCase;

    @Column(name = "purchase_order_id", nullable = false, updatable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long purchaseOrderId;

    @Column(name = "po_line_id", updatable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long poLineId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "incident_type", nullable = false, length = 50, updatable = false)
    private DeliveryIncidentType incidentType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "priority", nullable = false, length = 20)
    private IncidentPriority priority = IncidentPriority.UNASSESSED;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 30)
    private DeliveryIncidentStatus status = DeliveryIncidentStatus.OPEN;

    @Generated(event = EventType.INSERT)
    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "detected_at", nullable = false, insertable = false, updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime detectedAt;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "resolved_at", columnDefinition = "DATETIME(3)")
    private LocalDateTime resolvedAt;

    @Column(name = "resolution_summary", columnDefinition = "TEXT")
    private String resolutionSummary;

    protected DeliveryIncident() {
    }

    public DeliveryIncident(BusinessCase businessCase, Long purchaseOrderId, Long poLineId,
                            DeliveryIncidentType incidentType) {
        if (businessCase == null || businessCase.getBusinessCaseId() == null || businessCase.getBusinessCaseId() <= 0) {
            throw new IllegalArgumentException("A persisted business case is required");
        }
        if (purchaseOrderId == null || purchaseOrderId <= 0 || (poLineId != null && poLineId <= 0)) {
            throw new IllegalArgumentException("A positive order ID and a positive line ID when supplied are required");
        }
        if (incidentType == null) {
            throw new IllegalArgumentException("An incident type is required");
        }
        this.businessCase = businessCase;
        this.purchaseOrderId = purchaseOrderId;
        this.poLineId = poLineId;
        this.incidentType = incidentType;
    }

    public Long getDeliveryIncidentId() {
        return deliveryIncidentId;
    }

    public BusinessCase getBusinessCase() {
        return businessCase;
    }

    public Long getPurchaseOrderId() {
        return purchaseOrderId;
    }

    public Long getPoLineId() {
        return poLineId;
    }

    public DeliveryIncidentType getIncidentType() {
        return incidentType;
    }

    public IncidentPriority getPriority() {
        return priority;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public String getResolutionSummary() {
        return resolutionSummary;
    }

    public DeliveryIncidentStatus getStatus() {
        return status;
    }

    public LocalDateTime getDetectedAt() {
        return detectedAt;
    }
}
