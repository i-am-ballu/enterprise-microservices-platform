package com.resolveai.incident.detection;

import com.resolveai.audit.*;
import com.resolveai.evidence.IncidentEvidenceRecorder;
import com.resolveai.identity.service.CurrentRoleGuard;
import com.resolveai.incident.entity.*;
import com.resolveai.incident.repository.BusinessCaseRepository;
import com.resolveai.incident.repository.DeliveryIncidentRepository;
import com.resolveai.procurement.assessment.DeliverySourceValidator;
import com.resolveai.procurement.assessment.IncidentSourceLocks;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.util.UUID;

import static com.resolveai.audit.AuditAction.*;
import static com.resolveai.identity.entity.RoleCode.PROCUREMENT_EXECUTIVE;

@Service
class DeliveryIncidentCreationService implements DeliveryIncidentCreator {
    private final TransactionTemplate owner;
    private final JdbcTemplate jdbc;
    private final CurrentRoleGuard roles;
    private final IncidentSourceLocks locks;
    private final ProcurementDiscrepancyDetectionService detector;
    private final DeliverySourceValidator validator;
    private final DeliveryIncidentRepository incidents;
    private final BusinessCaseRepository cases;
    private final IncidentEvidenceRecorder evidence;
    private final AuditRecorder audit;
    private final IncidentAuditLookup lookup;

    DeliveryIncidentCreationService(PlatformTransactionManager manager, JdbcTemplate jdbc, CurrentRoleGuard roles,
                                    IncidentSourceLocks locks, ProcurementDiscrepancyDetectionService detector,
                                    DeliverySourceValidator validator, DeliveryIncidentRepository incidents,
                                    BusinessCaseRepository cases, IncidentEvidenceRecorder evidence,
                                    AuditRecorder audit, IncidentAuditLookup lookup) {
        this.owner = new TransactionTemplate(manager);
        owner.setIsolationLevel(TransactionTemplate.ISOLATION_REPEATABLE_READ);
        owner.setTimeout(30);
        this.jdbc = jdbc;
        this.roles = roles;
        this.locks = locks;
        this.detector = detector;
        this.validator = validator;
        this.incidents = incidents;
        this.cases = cases;
        this.evidence = evidence;
        this.audit = audit;
        this.lookup = lookup;
    }

    @Override
    public Result create(long order, long line) {
        long actor = IncidentCreationPolicy.actor();
        if (order <= 0 || line <= 0) throw new IllegalArgumentException("Positive PO and line required");
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Incident creation owns its transaction");
        }
        return owner.execute(tx -> {
            if (!tx.isNewTransaction() || !TransactionSynchronizationManager.isActualTransactionActive()
                    || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                throw new IllegalStateException("Fresh writable transaction required");
            }
            jdbc.execute((ConnectionCallback<Void>) c -> {
                verifyConnection(c.getAutoCommit(), c.isReadOnly(), c.getTransactionIsolation());
                return null;
            });
            // Deny a revoked principal before exposing whether an order or line exists.
            roles.requireActiveRole(actor, PROCUREMENT_EXECUTIVE);
            var involved = locks.lock(order, line);
            if (IncidentCreationPolicy.actor() != actor || involved.contains(actor)) {
                // Matching simulated flags alone are not trusted ingestion provenance.
                throw new AccessDeniedException("Independent initiator required");
            }
            roles.requireActiveRole(actor, PROCUREMENT_EXECUTIVE);
            jdbc.queryForList("""
                    SELECT delivery_incident_id FROM delivery_incident FORCE INDEX (idx_delivery_incident_order)
                    WHERE purchase_order_id=? FOR UPDATE
                    """, Long.class, order);
            return decide(order, line, actor);
        });
    }

    static void verifyConnection(boolean autoCommit, boolean readOnly, int isolation) {
        if (autoCommit || readOnly || isolation != Connection.TRANSACTION_REPEATABLE_READ) {
            throw new IllegalStateException("Writable repeatable-read connection required");
        }
    }

    private Result decide(long order, long line, long actor) {
        var candidate = IncidentCreationPolicy.candidate(incidents.findByPurchaseOrderId(order), order, line);
        var assessment = detector.detect(order, line);
        var blocked = IncidentCreationPolicy.blocked(assessment, line);
        if (blocked.isPresent()) return new Result(blocked.get(), null, null);
        var source = assessment.lines().getFirst().source();
        var sources = validator.validate(order, line, source.claims().effective().orElseThrow().id(),
                source.contributors());
        if (assessment.orderId() != order || sources.simulated() != assessment.simulated()) {
            throw new IllegalStateException("Inconsistent assessment provenance");
        }
        if (candidate.isPresent()) {
            var incident = candidate.get();
            var parent = incident.getBusinessCase();
            long id = incident.getDeliveryIncidentId();
            long caseId = parent.getBusinessCaseId();
            var members = incidents.findByBusinessCaseId(caseId);
            if (parent.getStatus() != BusinessCaseStatus.OPEN || members.size() != 1
                    || members.getFirst().getDeliveryIncidentId() != id) {
                throw new IllegalStateException("Ambiguous business case");
            }
            lookup.requireCreation(caseId, id, parent.getCreatedByUserId(), line);
            evidence.verify(id, sources);
            return new Result(Status.ALREADY_OPEN, caseId, id);
        }

        var parent = cases.save(new BusinessCase("PD-" + UUID.randomUUID(), "Partial delivery discrepancy", actor));
        long caseId = parent.getBusinessCaseId();
        UUID correlation = AuditEventCommand.newCorrelationId();
        record(caseId, actor, BUSINESS_CASE_CREATED, caseId, correlation, line);
        var incident = incidents.save(new DeliveryIncident(parent, order, line, DeliveryIncidentType.PARTIAL_DELIVERY));
        long id = incident.getDeliveryIncidentId();
        record(caseId, actor, DELIVERY_INCIDENT_CREATED, id, correlation, line);
        evidence.append(id, sources);
        record(caseId, actor, INCIDENT_EVIDENCE_CORRELATED, id, correlation, line);
        lookup.requireCreation(caseId, id, actor, line);
        evidence.verify(id, sources);
        return new Result(Status.CREATED, caseId, id);
    }

    private void record(long caseId, long actor, AuditAction action, long id, UUID correlation, long line) {
        Long event = audit.recordMandatory(new AuditEventCommand(caseId, AuditActorType.USER, actor, action,
                id, correlation, new AuditEventCommand.Source(AuditEntityType.PURCHASE_ORDER_LINE, line),
                AuditEventCommand.Detail.PARTIAL_DELIVERY));
        if (event == null || event <= 0) throw new IllegalStateException("Missing mandatory audit");
    }
}
