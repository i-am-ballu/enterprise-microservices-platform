package com.resolveai.procurement.review;

import com.resolveai.incident.detection.IncidentInvestigationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static com.resolveai.investigation.Investigation.*;
import static org.assertj.core.api.Assertions.*;

class IncidentInvestigationIntegrationTest extends AuditedIncidentFixture {
    @Autowired IncidentInvestigationService service;

    @Test
    void auditedContextAndConditionalImpactShareTheFixtureSnapshot() {
        awaitLaterObservation();
        balance(product, 700, 0, 1);
        var result = service.investigate(incident);
        assertThat(result.findings()).filteredOn(x -> x.kind() == Kind.DISCREPANCY).singleElement().satisfies(x -> {
            assertThat(x.references()).contains(new Reference(Source.GRN, f.grn));
            assertThat(x.quantity().orElseThrow().value()).isEqualByComparingTo("300");
        });
        assertThat(result.findings()).filteredOn(x -> x.kind() == Kind.CONDITIONAL_ASSUMPTION)
                .singleElement().satisfies(x -> assertThat(x.quantity().orElseThrow().value()).isEqualByComparingTo("200"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE business_case_id=?", Integer.class, parent)).isEqualTo(3);
    }

    @Test
    void receiptCompletionPreservesOriginalEvidenceAndOpenIncident() {
        var original = service.investigate(incident).findings().getFirst();
        f.receipt(f.line, 300);
        var current = service.investigate(incident);
        assertThat(current.findings().getFirst()).isEqualTo(original);
        assertThat(current.findings()).extracting(Finding::code).contains("NO_CURRENT_GAP").doesNotContain("PARTIAL_DELIVERY");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM delivery_incident WHERE delivery_incident_id=? AND status='OPEN'
                AND priority='UNASSESSED' AND resolved_at IS NULL
                """, Integer.class, incident)).isOne();
    }

    @Test
    void staleBalanceCannotExplainUpdatedCoverage() {
        balance(product, 700, 5, 1);
        var result = service.investigate(incident);
        assertThat(result.findings()).extracting(Finding::code).contains("STOCK_PREDATES_RECEIPT");
        assertThat(result.findings()).extracting(Finding::kind).doesNotContain(Kind.CONDITIONAL_ASSUMPTION);
    }

    @Test
    void tiedObservationsExposeConflict() {
        balance(product, 700, 0, 1);
        jdbc.update("""
                INSERT INTO inventory_snapshot(product_id,usable_quantity,unit_of_measure,snapshot_at,source_reference,is_simulated)
                SELECT product_id,600,unit_of_measure,snapshot_at,'Other',1 FROM inventory_snapshot WHERE product_id=?
                """, product);
        assertThat(service.investigate(incident).findings()).extracting(Finding::code)
                .contains("CONFLICTING_STOCK", "TIED_STOCK").doesNotContain("SIMULATED_SHORTAGE_IDENTIFIED");
    }

    @Test
    void differentExecutiveDenied() {
        new IncidentFixture(jdbc).login();
        assertThatThrownBy(() -> service.investigate(incident)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void anonymousDenied() {
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> service.investigate(incident)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void weakerIsolationRejected() {
        var tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThatThrownBy(() -> tx.execute(status -> service.investigate(incident)))
                .isInstanceOf(IllegalStateException.class).hasMessage("Repeatable read required");
    }

    @Test
    void unknownIncidentRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.investigate(Long.MAX_VALUE)).withMessage("Unknown incident");
    }
}
