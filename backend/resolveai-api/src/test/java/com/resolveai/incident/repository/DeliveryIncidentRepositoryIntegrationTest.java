package com.resolveai.incident.repository;

import com.resolveai.incident.entity.BusinessCase;
import com.resolveai.incident.entity.DeliveryIncident;
import com.resolveai.incident.entity.DeliveryIncidentStatus;
import com.resolveai.incident.entity.IncidentPriority;
import com.resolveai.procurement.entity.PurchaseOrder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;

import static com.resolveai.incident.entity.DeliveryIncidentType.PARTIAL_DELIVERY;
import static org.assertj.core.api.Assertions.assertThat;

class DeliveryIncidentRepositoryIntegrationTest extends IncidentTestSupport {
    private static final String INSERT = """
            INSERT INTO delivery_incident (business_case_id, purchase_order_id, po_line_id,
                incident_type, status, priority, detected_at, resolved_at, resolution_summary)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
    private static final LocalDateTime DETECTED = LocalDateTime.parse("2026-02-01T12:34:56.123");
    private BusinessCase parent;
    private Long caseId;

    @BeforeEach
    void createCase() {
        parent = saveCase();
        em.flush();
        caseId = parent.getBusinessCaseId();
    }

    private void insertOpen(Long target, Long po, Long scope) {
        jdbc.update(INSERT, target, po, scope, "PARTIAL_DELIVERY", "OPEN", "UNASSESSED", DETECTED, null, null);
    }

    private void insertResolution(String status, LocalDateTime resolved, String summary) {
        jdbc.update(INSERT, caseId, orderId, lineId, "PARTIAL_DELIVERY", status, "HIGH", DETECTED, resolved, summary);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void persistsExactScope(boolean wide) {
        Long scope = wide ? null : lineId;
        var saved = saveIncident(parent, scope);
        reload();
        assertThat(saved.getDeliveryIncidentId()).isPositive();
        var item = incidents.findById(saved.getDeliveryIncidentId()).orElseThrow();
        assertThat(item.getBusinessCase().getBusinessCaseId()).isEqualTo(caseId);
        assertThat(item.getPurchaseOrderId()).isEqualTo(orderId);
        assertThat(item.getPoLineId()).isEqualTo(scope);
        assertThat(item.getIncidentType()).isEqualTo(PARTIAL_DELIVERY);
        assertThat(item.getStatus()).isEqualTo(DeliveryIncidentStatus.OPEN);
        assertThat(item.getPriority()).isEqualTo(IncidentPriority.UNASSESSED);
        assertThat(item.getResolvedAt()).isNull();
        assertThat(item.getResolutionSummary()).isNull();
    }

    @Test
    void groupsMultipleIssues() {
        saveIncident(parent, lineId);
        saveIncident(parent, null);
        reload();
        assertThat(incidents.findByBusinessCaseId(caseId)).extracting(DeliveryIncident::getPoLineId)
                .containsExactly(lineId, null);
    }

    @Test
    void isolatesCases() {
        saveIncident(parent, lineId);
        saveIncident(cases.save(new BusinessCase(code + "-B", "Other", creatorId)), null);
        reload();
        assertThat(incidents.findByBusinessCaseId(caseId)).extracting(DeliveryIncident::getPoLineId)
                .containsExactly(lineId);
    }

    @Test
    void isolatesOrders() {
        saveIncident(parent, lineId);
        var other = new PurchaseOrder(code + "-B", supplier, creatorId, date, true);
        em.persist(other);
        insertOpen(caseId, other.getPurchaseOrderId(), null);
        reload();
        assertThat(incidents.findByPurchaseOrderId(orderId)).extracting(DeliveryIncident::getPoLineId)
                .containsExactly(lineId);
    }

    @Test
    void lineHistoryIncludesResolvedButCandidatesDoNot() {
        insertResolution("RESOLVED", DETECTED, "Historical fixture");
        saveIncident(parent, lineId);
        saveIncident(parent, null);
        reload();
        assertThat(incidents.findByOrderLineScope(orderId, lineId)).hasSize(2);
        assertThat(incidents.findOpenCandidates(orderId, lineId, PARTIAL_DELIVERY))
                .extracting(DeliveryIncident::getPoLineId).containsExactly(lineId);
    }

    @Test
    void nullScopeIsNeverAWildcard() {
        saveIncident(parent, null);
        saveIncident(parent, lineId);
        reload();
        assertThat(incidents.findOpenCandidates(orderId, null, PARTIAL_DELIVERY))
                .singleElement().satisfies(item -> assertThat(item.getPoLineId()).isNull());
    }

    @Test
    void preservesAllCandidatesAndHistoricalOccurrences() {
        insertResolution("RESOLVED", DETECTED, "Earlier");
        insertResolution("RESOLVED", DETECTED.plusHours(1), "Later");
        var one = saveIncident(parent, lineId);
        var two = saveIncident(parent, lineId);
        reload();
        assertThat(incidents.findByOrderLineScope(orderId, lineId)).hasSize(4);
        assertThat(incidents.findOpenCandidates(orderId, lineId, PARTIAL_DELIVERY))
                .extracting(DeliveryIncident::getDeliveryIncidentId)
                .containsExactly(one.getDeliveryIncidentId(), two.getDeliveryIncidentId());
    }

    @ParameterizedTest
    @ValueSource(longs = {0, Long.MAX_VALUE})
    void rejectsInvalidCase(long id) {
        assertThat(cases.findById(id)).isEmpty();
        rejectsReference(id, "fk_delivery_incident_case", "chk_delivery_incident_case_positive",
                () -> insertOpen(id, orderId, lineId));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, Long.MAX_VALUE})
    void directOrderKeyAppliesEvenWithoutLine(long id) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE purchase_order_id = ?",
                Integer.class, id)).isZero();
        rejectsReference(id, "fk_delivery_incident_order", "chk_delivery_incident_order_positive",
                () -> insertOpen(caseId, id, null));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, Long.MAX_VALUE})
    void rejectsInvalidLine(long id) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order_line WHERE po_line_id = ?",
                Integer.class, id)).isZero();
        rejectsReference(id, "fk_delivery_incident_line_order", "chk_delivery_incident_line_positive",
                () -> insertOpen(caseId, orderId, id));
    }

    @Test
    void rejectsLineFromAnotherOrder() {
        var other = new PurchaseOrder(code + "-B", supplier, creatorId, date, true);
        em.persist(other);
        em.flush();
        rejects(1452, "fk_delivery_incident_line_order", () -> insertOpen(caseId, other.getPurchaseOrderId(), lineId));
    }

    @ParameterizedTest
    @CsvSource({"type,partial_delivery", "type,DELAY", "status,open", "status,CLOSED",
            "priority,high", "priority,CRITICAL"})
    void rejectsUnknownOrLowercaseCodes(String field, String value) {
        rejects(3819, "chk_delivery_incident_" + field, () -> jdbc.update(INSERT, caseId, orderId, lineId,
                field.equals("type") ? value : "PARTIAL_DELIVERY", field.equals("status") ? value : "OPEN",
                field.equals("priority") ? value : "LOW", DETECTED, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"openTime", "openSummary", "missingTime", "blankSummary"})
    void rejectsInconsistentResolution(String field) {
        String status = field.startsWith("open") ? "OPEN" : "RESOLVED";
        LocalDateTime time = field.equals("openTime") || field.equals("blankSummary") ? DETECTED : null;
        String summary = switch (field) {
            case "openTime" -> null;
            case "blankSummary" -> "  ";
            default -> "Details";
        };
        rejects(3819, "chk_delivery_incident_resolution", () -> insertResolution(status, time, summary));
    }

    @Test
    void rejectsReversedTimes() {
        rejects(3819, "chk_delivery_incident_resolution_time",
                () -> insertResolution("RESOLVED", DETECTED.minusNanos(1_000_000), "Too early"));
    }

    @Test
    void reloadsHistoricalResolutionAndExactUtcTime() {
        var time = DETECTED.plusNanos(1_000_000);
        insertResolution("RESOLVED", time, "Verified fixture");
        reload();
        var item = incidents.findByBusinessCaseId(caseId).getFirst();
        assertThat(item.getStatus()).isEqualTo(DeliveryIncidentStatus.RESOLVED);
        assertThat(item.getResolutionSummary()).isEqualTo("Verified fixture");
        assertThat(item.getPriority()).isEqualTo(IncidentPriority.HIGH);
        verifyTime("SELECT CAST(resolved_at AS CHAR) FROM delivery_incident WHERE delivery_incident_id = ?",
                item.getDeliveryIncidentId(), time, item.getResolvedAt());
        assertThat(incidents.findByStatus(DeliveryIncidentStatus.RESOLVED, PageRequest.of(0, 10))).contains(item);
    }

    @Test
    void generatesUtcDetectionTime() {
        var saved = saveIncident(parent, lineId);
        reload();
        var stored = incidents.findById(saved.getDeliveryIncidentId()).orElseThrow();
        verifyTime("SELECT CAST(detected_at AS CHAR) FROM delivery_incident WHERE delivery_incident_id = ?",
                saved.getDeliveryIncidentId(), saved.getDetectedAt(), stored.getDetectedAt());
    }
}
