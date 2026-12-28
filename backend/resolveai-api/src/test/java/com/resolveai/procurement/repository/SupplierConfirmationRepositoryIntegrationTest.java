package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.PurchaseOrderLine;
import com.resolveai.procurement.entity.PurchaseOrderStatus;
import com.resolveai.procurement.entity.Supplier;
import com.resolveai.procurement.entity.SupplierConfirmation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static com.resolveai.procurement.entity.SupplierConfirmationType.DELIVERY_CLAIM;
import static com.resolveai.procurement.entity.SupplierConfirmationType.DELIVERY_COMMITMENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SupplierConfirmationRepositoryIntegrationTest extends PurchaseOrderTestSupport {

    @Autowired
    SupplierConfirmationRepository statements;

    private PurchaseOrderLine line;

    @BeforeEach
    void prepareLine() {
        line = new PurchaseOrderLine(saveOrder(code), 1, product, new BigDecimal("1000"));
        em.persist(line);
        em.flush();
    }

    private SupplierConfirmation claim(int revision, String quantity, SupplierConfirmation prior) {
        return new SupplierConfirmation(line, "Doc-É", revision, DELIVERY_CLAIM,
                new BigDecimal(quantity), null, true, "Source-" + revision, prior);
    }

    @Test
    void storesExactUtcTimesAndReloadsByBusinessIdentity() {
        var supplied = OffsetDateTime.parse("2020-01-01T01:00:00.123+02:00");
        var saved = statements.save(new SupplierConfirmation(line, " Doc-A ", 1, DELIVERY_COMMITMENT,
                new BigDecimal("999999999999999.9999"), supplied, true, " Archive/A ", null));
        Long id = saved.getConfirmationId();
        assertThat(id).isPositive();
        assertThat(ZoneOffset.of(jdbc.queryForObject("SELECT @@session.time_zone", String.class)))
                .isEqualTo(ZoneOffset.UTC);
        var raw = jdbc.queryForMap("""
                SELECT CAST(recorded_at AS CHAR) AS recorded, CAST(promised_at AS CHAR) AS promised
                FROM supplier_confirmation WHERE confirmation_id = ?
                """, id);
        String recorded = (String) raw.get("recorded");
        assertThat(recorded).matches(".*[.][0-9]{3}");
        var stored = LocalDateTime.parse(recorded.replace(' ', 'T'));
        assertThat(saved.getRecordedAt()).isEqualTo(stored);
        assertThat(raw.get("promised")).isEqualTo("2019-12-31 23:00:00.123");
        assertThat(saved.getPromisedAt()).isEqualTo(LocalDateTime.parse("2019-12-31T23:00:00.123"));
        reload();

        var loaded = statements.findByDocumentIdentity(supplier.getSupplierId(), "Doc-A", 1, line.getPoLineId())
                .orElseThrow();
        assertThat(statements.existsByDocumentIdentity(supplier.getSupplierId(), "Doc-A", 1, line.getPoLineId())).isTrue();
        assertThat(loaded.getConfirmationId()).isEqualTo(id);
        assertThat(loaded.getRecordedAt()).isEqualTo(stored);
        assertThat(loaded.getPromisedAt()).isEqualTo(saved.getPromisedAt());
        assertThat(loaded.getConfirmedQuantity()).isEqualTo(saved.getConfirmedQuantity());
        assertThat(loaded.getSourceReference()).isEqualTo("Archive/A");
        assertThat(loaded.getConfirmationType()).isEqualTo(DELIVERY_COMMITMENT);
        assertThat(loaded.getSupplier().getSupplierId()).isEqualTo(supplier.getSupplierId());
        assertThat(loaded.isSimulated()).isTrue();
    }

    @Test
    void preservesOriginalCorrectionAndIndependentEvidenceWithoutChangingOrder() {
        var first = statements.save(claim(1, "1200", null));
        var correction = statements.save(claim(2, "0", first));
        var independent = statements.save(claim(3, "0.0001", null));
        var secondLine = new PurchaseOrderLine(line.getPurchaseOrder(), 2, product, BigDecimal.ONE);
        em.persist(secondLine);
        var other = statements.save(new SupplierConfirmation(secondLine, "Doc-É", 1, DELIVERY_CLAIM,
                BigDecimal.ONE, null, true, "Source-1", null));
        var orderId = line.getPurchaseOrder().getPurchaseOrderId();
        reload();

        var original = statements.findById(first.getConfirmationId()).orElseThrow();
        assertThat(original.getConfirmedQuantity()).isEqualByComparingTo("1200");
        assertThat(original.getPromisedAt()).isNull();
        var successor = statements.findBySupersedes_ConfirmationId(first.getConfirmationId()).orElseThrow();
        assertThat(successor.getConfirmationId()).isEqualTo(correction.getConfirmationId());
        assertThat(successor.getConfirmedQuantity()).isEqualByComparingTo("0");
        assertThat(successor.getSupersedes().getConfirmationId()).isEqualTo(first.getConfirmationId());
        assertThat(statements.findById(independent.getConfirmationId()).orElseThrow().getSupersedes()).isNull();
        assertThat(statements.findByPurchaseOrder_PurchaseOrderIdOrderByRecordedAtAscConfirmationIdAsc(orderId))
                .extracting(SupplierConfirmation::getConfirmationId)
                .containsExactly(first.getConfirmationId(), correction.getConfirmationId(),
                        independent.getConfirmationId(), other.getConfirmationId());
        assertThat(statements.findByPurchaseOrderLine_PoLineIdOrderByRecordedAtAscConfirmationIdAsc(line.getPoLineId()))
                .extracting(SupplierConfirmation::getDocumentRevision).containsExactly(1, 2, 3);
        assertThat(original.getPurchaseOrder().getStatus()).isEqualTo(PurchaseOrderStatus.OPEN);
        assertThat(original.getPurchaseOrderLine().getOrderedQuantity()).isEqualByComparingTo("1000");
        assertThat(original.getPurchaseOrderLine().getUnitOfMeasure()).isEqualTo("KG");
    }

    @Test
    void rejectsIdenticalReimportWithoutCreatingANewStatement() {
        statements.save(claim(1, "1000", null));
        assertThatThrownBy(() -> statements.save(claim(1, "1000", null)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_confirmation_identity");
    }

    @Test
    void allEvidenceForeignKeysRestrictUpdatesAndDeletes() {
        var constraints = jdbc.queryForList("""
                SELECT constraint_name FROM information_schema.referential_constraints
                WHERE constraint_schema = DATABASE() AND table_name = 'supplier_confirmation'
                  AND delete_rule = 'RESTRICT' AND update_rule = 'RESTRICT'
                """, String.class);
        assertThat(constraints).containsExactlyInAnyOrder("fk_confirmation_order_supplier",
                "fk_confirmation_line_order", "fk_confirmation_supersedes");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Doc-É", "doc-e"})
    void rejectsExactAndCollationConflictingIdentities(String reference) {
        statements.save(claim(1, "1000", null));
        assertThatThrownBy(() -> statements.save(new SupplierConfirmation(line, reference, 1,
                DELIVERY_CLAIM, BigDecimal.ONE, null, true, "Other", null)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_confirmation_identity");
    }

    @Test
    void preventsBranchingCorrections() {
        var original = statements.save(claim(1, "1000", null));
        statements.save(claim(2, "700", original));
        assertThatThrownBy(() -> statements.save(claim(3, "800", original)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_confirmation_supersedes");
    }

    @Test
    void rejectsCorrectionAcrossLines() {
        var original = statements.save(claim(1, "1000", null));
        var other = new PurchaseOrderLine(line.getPurchaseOrder(), 2, product, BigDecimal.TEN);
        em.persist(other);
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(other, "Doc-É", 2,
                DELIVERY_CLAIM, BigDecimal.ONE, null, true, "Source", original));
    }

    @ParameterizedTest
    @CsvSource({
            "DELIVERY_CLAIM, -1, quantity",
            "DELIVERY_COMMITMENT, 0, quantity",
            "DELIVERY_COMMITMENT, 1, promise",
            "delivery_claim, 1, type",
            "OTHER, 1, type"
    })
    void checksStatementRulesForDirectWriters(String type, int quantity, String constraint) {
        var promise = constraint.equals("promise") ? null : date.atStartOfDay();
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO supplier_confirmation
                    (purchase_order_id, supplier_id, po_line_id, supplier_reference, document_revision,
                     confirmation_type, confirmed_quantity, promised_at, is_simulated, source_reference)
                VALUES (?, ?, ?, 'Doc', 1, ?, ?, ?, 1, 'Source')
                """, line.getPurchaseOrder().getPurchaseOrderId(), supplier.getSupplierId(), line.getPoLineId(),
                type, quantity, promise))
                .isInstanceOf(DataAccessException.class).rootCause().hasMessageContaining("chk_confirmation_" + constraint);
    }

    @ParameterizedTest
    @ValueSource(strings = {"order_supplier", "line_order", "supersedes"})
    void enforcesCompositeKeysEvenForDirectWriters(String constraint) {
        var otherSupplier = new Supplier(code + "-2", "Other", true, true);
        em.persist(otherSupplier);
        var otherOrder = saveOrder(code + "-2");
        var otherLine = new PurchaseOrderLine(otherOrder, 1, product, BigDecimal.ONE);
        em.persist(otherLine);
        var prior = statements.save(claim(1, "1000", null));
        em.flush();
        Long supplierId = constraint.equals("order_supplier") ? otherSupplier.getSupplierId() : supplier.getSupplierId();
        Long orderId = constraint.equals("supersedes") ? otherOrder.getPurchaseOrderId()
                : line.getPurchaseOrder().getPurchaseOrderId();
        Long lineId = constraint.equals("order_supplier") ? line.getPoLineId() : otherLine.getPoLineId();
        Long predecessor = constraint.equals("supersedes") ? prior.getConfirmationId() : null;
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO supplier_confirmation
                    (purchase_order_id, supplier_id, po_line_id, supplier_reference, document_revision,
                     confirmation_type, confirmed_quantity, is_simulated, source_reference, supersedes_confirmation_id)
                VALUES (?, ?, ?, 'Doc-É', 2, 'DELIVERY_CLAIM', 1, 1, 'Source', ?)
                """, orderId, supplierId, lineId, predecessor))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_confirmation_" + constraint);
    }
}
