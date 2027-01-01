package com.resolveai.incident.detection;

import com.resolveai.audit.IncidentAuditLookup;
import com.resolveai.evidence.IncidentImpactEvidence;
import com.resolveai.identity.service.IdentityService;
import com.resolveai.impact.BusinessImpactAnalysis;
import com.resolveai.impact.ImpactAssessment;
import com.resolveai.incident.entity.BusinessCaseStatus;
import com.resolveai.incident.repository.DeliveryIncidentRepository;
import com.resolveai.procurement.impact.ImpactSourceReader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import static com.resolveai.identity.entity.RoleCode.PROCUREMENT_EXECUTIVE;

/** Internal orchestration for the authenticated creator of an audited partial-delivery incident. */
public class IncidentImpactService {
    private final IdentityService identity;
    private final DeliveryIncidentRepository incidents;
    private final IncidentAuditLookup audit;
    private final IncidentImpactEvidence evidence;
    private final ProcurementDiscrepancyDetectionService detector;
    private final ImpactSourceReader sources;
    private final BusinessImpactAnalysis analysis;
    private final JdbcTemplate jdbc;

    IncidentImpactService(IdentityService identity, DeliveryIncidentRepository incidents, IncidentAuditLookup audit,
                          IncidentImpactEvidence evidence, ProcurementDiscrepancyDetectionService detector,
                          ImpactSourceReader sources, BusinessImpactAnalysis analysis, JdbcTemplate jdbc) {
        this.identity = identity;
        this.incidents = incidents;
        this.audit = audit;
        this.evidence = evidence;
        this.detector = detector;
        this.sources = sources;
        this.analysis = analysis;
        this.jdbc = jdbc;
    }

    static void requireReader(long actor, IdentityService identity, JdbcTemplate jdbc) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Missing impact transaction");
        }
        jdbc.execute((ConnectionCallback<Void>) c -> {
            if (c.getAutoCommit() || c.getTransactionIsolation() != Connection.TRANSACTION_REPEATABLE_READ) {
                throw new IllegalStateException("Repeatable read required");
            }
            return null;
        });
        if (!identity.getRoleCodes(actor).contains(PROCUREMENT_EXECUTIVE)) {
            throw new AccessDeniedException("Active Procurement Executive required");
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ImpactAssessment assess(long incidentId) {
        return assessPosition(incidentId).impact();
    }

    record Position(ImpactAssessment impact, ProcurementDiscrepancyAssessment.Result discrepancy) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Position assessPosition(long incidentId) {
        long actor = IncidentCreationPolicy.actor();
        if (incidentId <= 0) throw new IllegalArgumentException("Positive incident ID required");
        requireReader(actor, identity, jdbc);
        var incident = incidents.findById(incidentId).orElseThrow(() -> new IllegalArgumentException("Unknown incident"));
        var parent = incident.getBusinessCase();
        if (parent.getCreatedByUserId() != actor) throw new AccessDeniedException("Incident creator required");
        long order = incident.getPurchaseOrderId();
        long caseId = parent.getBusinessCaseId();
        Long line = incident.getPoLineId();
        if (line == null || line <= 0 || parent.getStatus() != BusinessCaseStatus.OPEN
                || incidents.findByBusinessCaseId(caseId).size() != 1
                || IncidentCreationPolicy.candidate(incidents.findByPurchaseOrderId(order), order, line)
                .map(i -> i.getDeliveryIncidentId() != incidentId).orElse(true)) {
            throw new IllegalStateException("Unsupported incident scope");
        }
        audit.requireCreation(caseId, incidentId, actor, line);
        var current = detector.detect(order, line);
        var links = evidence.verifiedIds(incidentId, order, line, current.simulated());
        if (current.lines().size() != 1 || current.lines().getFirst().source().lineId() != line) {
            throw new IllegalStateException("Incomplete impact scope");
        }
        var result = current.lines().getFirst();
        var position = result.source();
        var facts = sources.read(order, position, current.simulated(), current.evaluatedAt());
        var impact = analysis.evaluate(incidentId, caseId, links, position, current.receiptStatus(),
                current.documents(), current.receiptReasons(), facts, result.outstanding(),
                result.findings().contains(ProcurementDiscrepancyAssessment.Finding.PARTIAL_DELIVERY));
        return new Position(impact, result);
    }
}

@Configuration(proxyBeanMethods = false)
class IncidentImpactConfiguration {
    @Bean
    IncidentImpactService incidentImpactService(IdentityService identity, DeliveryIncidentRepository incidents,
            IncidentAuditLookup audit, IncidentImpactEvidence evidence, ProcurementDiscrepancyDetectionService detector,
            ImpactSourceReader sources, BusinessImpactAnalysis analysis, JdbcTemplate jdbc) {
        return new IncidentImpactService(identity, incidents, audit, evidence, detector, sources, analysis, jdbc);
    }
}
