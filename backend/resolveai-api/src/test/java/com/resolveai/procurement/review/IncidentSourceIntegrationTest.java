package com.resolveai.procurement.review;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import com.resolveai.evidence.IncidentEvidenceRecorder;
import com.resolveai.incident.detection.DeliveryIncidentCreator;
import com.resolveai.incident.entity.*;
import com.resolveai.incident.repository.*;
import com.resolveai.procurement.assessment.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
@Transactional
class IncidentSourceIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired IncidentSourceLocks locks;
    @Autowired DeliverySourceValidator validator;
    @Autowired ProcurementDiscrepancySource source;
    @Autowired DeliveryIncidentCreator creator;
    @Autowired IncidentEvidenceRecorder evidence;
    @Autowired BusinessCaseRepository cases;
    @Autowired DeliveryIncidentRepository incidents;
    IncidentFixture f;

    @BeforeEach
    void setup() {
        f = new IncidentFixture(jdbc);
        f.login();
    }

    @AfterEach
    void logout() { SecurityContextHolder.clearContext(); }

    @AfterTransaction
    void cleanup() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE po_number=?", Integer.class, f.code))
                .isZero();
    }

    @Test
    void refusesAmbientSnapshot() {
        source.read(f.order);
        assertThatThrownBy(() -> creator.create(f.order, f.line))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("owns its transaction");
    }

    @Test
    void unknownOrder() {
        assertThatThrownBy(() -> locks.lock(Long.MAX_VALUE, f.line))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown order");
    }

    @Test
    void wrongLine() {
        assertThatThrownBy(() -> locks.lock(f.order, Long.MAX_VALUE))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown order line");
    }

    @Test
    void persistedAttributionIncludesPriorReviewers() {
        jdbc.update(WarehouseReviewFixtures.INSERT, f.grn, null, null, f.actor, 1,
                "CONFIRMED_RECEIPT", "RECEIPT_VERIFIED", WarehouseReviewFixtures.uuid(), 1);
        assertThat(locks.lock(f.order, f.line)).containsExactlyInAnyOrder(f.actor, f.warehouse);
    }

    @Test
    void foreignContributionRejected() {
        var line = source.read(f.order).lines().getFirst();
        assertThatThrownBy(() -> validator.validate(f.order, f.line, line.claims().effective().orElseThrow().id(),
                List.of(Long.MAX_VALUE))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void repeatedContributionDeduplicated() {
        assertThat(locks.lock(f.order, f.line)).containsExactly(f.warehouse);
        var line = source.read(f.order).lines().getFirst();
        var receipt = line.contributors().getFirst();
        var sources = validator.validate(f.order, f.line, line.claims().effective().orElseThrow().id(),
                List.of(receipt, receipt));
        var parent = cases.save(new BusinessCase(f.code, "Fixture", f.actor));
        long incident = incidents.save(new DeliveryIncident(parent, f.order, f.line,
                DeliveryIncidentType.PARTIAL_DELIVERY)).getDeliveryIncidentId();
        evidence.append(incident, sources);
        evidence.verify(incident, sources);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM evidence_reference WHERE delivery_incident_id=?",
                Integer.class, incident)).isEqualTo(5);
    }
}
