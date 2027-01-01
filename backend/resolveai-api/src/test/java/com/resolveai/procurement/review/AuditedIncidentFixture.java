package com.resolveai.procurement.review;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import com.resolveai.audit.*;
import com.resolveai.evidence.IncidentEvidenceRecorder;
import com.resolveai.incident.entity.*;
import com.resolveai.incident.repository.*;
import com.resolveai.procurement.assessment.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static com.resolveai.audit.AuditAction.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
@Transactional
abstract class AuditedIncidentFixture {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    @Autowired BusinessCaseRepository cases;
    @Autowired DeliveryIncidentRepository incidents;
    @Autowired ProcurementDiscrepancySource source;
    @Autowired DeliverySourceValidator validator;
    @Autowired IncidentEvidenceRecorder evidence;
    @Autowired AuditRecorder audit;
    IncidentFixture f;
    long incident;
    long parent;
    long product;

    @BeforeEach
    void auditedFixture() {
        f = new IncidentFixture(jdbc);
        f.login();
        product = jdbc.queryForObject("SELECT product_id FROM purchase_order_line WHERE po_line_id=?", Long.class, f.line);
        var position = source.read(f.order).lines().getFirst();
        var scope = validator.validate(f.order, f.line, position.claims().effective().orElseThrow().id(),
                position.contributors());
        var businessCase = cases.save(new BusinessCase(f.code, "Fixture", f.actor));
        parent = businessCase.getBusinessCaseId();
        incident = incidents.save(new DeliveryIncident(businessCase, f.order, f.line,
                DeliveryIncidentType.PARTIAL_DELIVERY)).getDeliveryIncidentId();
        evidence.append(incident, scope);
        var correlation = UUID.randomUUID();
        for (var action : new AuditAction[]{BUSINESS_CASE_CREATED, DELIVERY_INCIDENT_CREATED, INCIDENT_EVIDENCE_CORRELATED}) {
            audit.recordMandatory(new AuditEventCommand(parent, AuditActorType.USER, f.actor, action,
                    action == BUSINESS_CASE_CREATED ? parent : incident, correlation,
                    new AuditEventCommand.Source(AuditEntityType.PURCHASE_ORDER_LINE, f.line),
                    AuditEventCommand.Detail.PARTIAL_DELIVERY));
        }
        jdbc.update("""
                INSERT INTO production_requirement(po_line_id,required_quantity,required_by,source_reference,is_simulated)
                VALUES (?,900,UTC_TIMESTAMP(3)+INTERVAL 1 DAY,'Fixture',1)
                """, f.line);
    }

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    @AfterTransaction
    void rolledBack() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE po_number=?", Integer.class, f.code))
                .isZero();
    }

    void awaitLaterObservation() {
        // Two records in the same millisecond cannot establish temporal order.
        for (int attempt = 0; attempt < 20; attempt++) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT UTC_TIMESTAMP(3)>MAX(recorded_at) FROM goods_receipt_note WHERE purchase_order_id=?
                    """, Boolean.class, f.order))) return;
            java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
        }
        fail("No later millisecond for inventory observation");
    }

    void balance(long productId, int units, int secondsAgo, int simulated) {
        jdbc.update("""
                INSERT INTO inventory_snapshot(product_id,usable_quantity,unit_of_measure,snapshot_at,source_reference,is_simulated)
                VALUES (?,?,'EA',UTC_TIMESTAMP(3)-INTERVAL ? SECOND,'Fixture',?)
                """, productId, units, secondsAgo, simulated);
    }

}
