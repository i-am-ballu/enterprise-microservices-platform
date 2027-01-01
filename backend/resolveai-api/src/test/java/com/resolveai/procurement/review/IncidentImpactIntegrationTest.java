package com.resolveai.procurement.review;

import com.resolveai.incident.detection.IncidentImpactService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static com.resolveai.impact.ImpactAssessment.Reason.*;
import static com.resolveai.impact.ImpactAssessment.Status.*;
import static org.assertj.core.api.Assertions.*;

class IncidentImpactIntegrationTest extends AuditedIncidentFixture {
    @Autowired IncidentImpactService service;

    @Test
    void sharedSnapshotReadsUncommittedSourcesWithoutWriting() {
        jdbc.update("""
                INSERT INTO procurement_invoice(supplier_invoice_number,supplier_id,purchase_order_id,invoice_date,
                  source_reference,is_simulated) VALUES (?,?,?,UTC_DATE(),'Fixture',1)
                """, f.code, f.supplier, f.order);
        jdbc.update("""
                INSERT INTO procurement_invoice_line(procurement_invoice_id,purchase_order_id,po_line_id,invoiced_quantity)
                VALUES (?,?,?,1000)
                """, f.last(), f.order, f.line);
        awaitLaterObservation();
        balance(product, 700, 0, 1);
        var result = service.assess(incident);
        assertThat(result.status()).isEqualTo(UNKNOWN);
        assertThat(result.invoiceQuantity().orElseThrow()).isEqualByComparingTo("1000");
        assertThat(result.missing().orElseThrow()).isEqualByComparingTo("300");
        assertThat(result.simulation().orElseThrow().potentialShortage()).isEqualByComparingTo("200");
        assertThat(result.evidenceIds()).hasSize(5);
        assertThat(result.sources().demands()).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE business_case_id=?", Integer.class, parent))
                .isEqualTo(3);
    }

    @Test
    void additionalReceiptPreservesHistoricalScope() {
        balance(product, 700, 5, 1);
        var links = service.assess(incident).evidenceIds();
        f.receipt(f.line, 300);
        var stale = service.assess(incident);
        assertThat(stale.missing().orElseThrow()).isZero();
        assertThat(stale.reasons()).contains(STOCK_PREDATES_RECEIPT);
        assertThat(stale.simulation()).isEmpty();
        awaitLaterObservation();
        balance(product, 1000, 0, 1);
        var result = service.assess(incident);
        assertThat(result.simulation().orElseThrow().status()).isEqualTo(NO_SHORTAGE);
        assertThat(result.evidenceIds()).isEqualTo(links);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM delivery_incident WHERE delivery_incident_id=? AND status='OPEN'
                AND priority='UNASSESSED' AND resolved_at IS NULL
                """, Integer.class, incident)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE business_case_id=?", Integer.class, parent))
                .isEqualTo(3);
    }

    @Test
    void unrelatedProductOtherContextAndFutureStockAreExcluded() {
        var other = new IncidentFixture(jdbc);
        balance(jdbc.queryForObject("SELECT product_id FROM purchase_order_line WHERE po_line_id=?",
                Long.class, other.line), 500, 0, 1);
        balance(product, 1000, 0, 0);
        balance(product, 1000, -3600, 1);
        jdbc.update("""
                INSERT INTO inventory_snapshot(product_id,usable_quantity,unit_of_measure,snapshot_at,recorded_at,
                source_reference,is_simulated) VALUES (?,800,'EA',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3)+INTERVAL 1 DAY,'Late',1)
                """, product);
        var result = service.assess(incident);
        assertThat(result.sources().balances()).isEmpty();
        assertThat(result.sources().demands()).hasSize(1);
        assertThat(result.reasons()).contains(MISSING_STOCK);
    }

    @Test
    void crossOrderSameProductDemandCompetes() {
        var other = new IncidentFixture(jdbc);
        jdbc.update("""
                INSERT INTO purchase_order_line(purchase_order_id,line_number,product_id,product_code,description,
                ordered_quantity,unit_of_measure) SELECT ?,2,product_id,product_code,description,1000,'EA'
                FROM purchase_order_line WHERE po_line_id=?
                """, other.order, f.line);
        jdbc.update("""
                INSERT INTO production_requirement(po_line_id,required_quantity,required_by,source_reference,is_simulated)
                VALUES (?,50,UTC_TIMESTAMP(3)+INTERVAL 1 HOUR,'Other',1)
                """, f.last());
        var result = service.assess(incident);
        assertThat(result.status()).isEqualTo(REVIEW_REQUIRED);
        assertThat(result.reasons()).contains(COMPETING_DEMAND);
    }

    @Test
    void independentSnapshotCannotSeeUncommittedMembership() {
        var transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setReadOnly(true);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThatThrownBy(() -> transaction.execute(tx -> service.assess(incident)))
                .isInstanceOf(com.resolveai.identity.service.UserNotFoundException.class);
    }

    @Test
    void rejectsWeakerIsolationBeforeReading() {
        var transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThatThrownBy(() -> transaction.execute(tx -> service.assess(incident)))
                .isInstanceOf(IllegalStateException.class).hasMessage("Repeatable read required");
    }

    @Test
    void otherExecutiveCannotReadIncident() {
        new IncidentFixture(jdbc).login();
        assertThatThrownBy(() -> service.assess(incident)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void missingIncident() {
        assertThatIllegalArgumentException().isThrownBy(() -> service.assess(Long.MAX_VALUE))
                .withMessage("Unknown incident");
    }
}
