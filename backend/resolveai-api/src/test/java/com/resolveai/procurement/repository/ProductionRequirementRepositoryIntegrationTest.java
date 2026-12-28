package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.ProductionRequirement;
import com.resolveai.procurement.entity.PurchaseOrderLine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionRequirementRepositoryIntegrationTest extends ProductionEvidenceTestSupport {
    private static final String INSERT = """
            INSERT INTO production_requirement
              (po_line_id, required_quantity, required_by, source_reference, is_simulated)
            VALUES (?, ?, ?, ?, ?)
            """;

    @ParameterizedTest
    @ValueSource(strings = {"0.0001", "900", "999999999999999.9999"})
    void persistsExactDemandAndUtcDeadline(String input) {
        assertThat(requirements.findByOrderLineAndContext(poLine.getPoLineId(), true)).isEmpty();
        var saved = demand(input, at);
        reload();
        Long id = saved.getProductionRequirementId();
        assertThat(id).isPositive();
        var stored = requirements.findById(id).orElseThrow();
        assertThat(stored.getRequiredQuantity()).isEqualTo(new BigDecimal(input).setScale(4));
        assertThat(saved.getRequiredBy()).isEqualTo(utc);
        verifyStoredTimes("""
                SELECT CAST(recorded_at AS CHAR), CAST(required_by AS CHAR)
                FROM production_requirement WHERE production_requirement_id = ?
                """, id, saved.getRecordedAt(), stored.getRecordedAt(), stored.getRequiredBy());
    }

    @Test
    void retainsRepeatedObservationsAndFiltersByLineContextAndInclusiveDeadline() {
        var other = new PurchaseOrderLine(order, 2, product, BigDecimal.ONE);
        em.persist(other);
        requirements.save(new ProductionRequirement(other, BigDecimal.ONE, at, code, true));
        var later = demand("500", at.plusDays(1));
        var first = demand("400", at);
        var again = demand("400", at);
        reload();
        Long id = poLine.getPoLineId();
        var all = requirements.findByOrderLineAndContext(id, true);
        assertThat(all).extracting(ProductionRequirement::getProductionRequirementId)
                .containsExactly(first.getProductionRequirementId(), again.getProductionRequirementId(),
                        later.getProductionRequirementId());
        assertThat(requirements.findByOrderLineAndSourceReference(id, code)).containsExactlyElementsOf(all);
        assertThat(requirements.findDueBy(id, true, utc)).containsExactlyElementsOf(all.subList(0, 2));
        assertThat(requirements.findDueBy(id, true, utc.minusNanos(1_000_000))).isEmpty();
        assertThat(requirements.findDueBy(id, false, utc)).isEmpty();
    }

    @Test
    void usesOriginalLineUnitAfterMasterChanges() {
        var saved = demand("900", at);
        reload();
        jdbc.update("UPDATE product SET active = 0, unit_of_measure = 'EA' WHERE product_id = ?", product.getProductId());
        jdbc.update("UPDATE supplier SET active = 0 WHERE supplier_id = ?", supplier.getSupplierId());
        var stored = requirements.findById(saved.getProductionRequirementId()).orElseThrow();
        assertThat(stored.getUnitOfMeasure()).isEqualTo("KG");
        assertThat(stored.getPurchaseOrderLine().getProduct().getUnitOfMeasure()).isEqualTo("EA");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void rejectsNonpositiveDemand(int amount) {
        expectConstraint(3819, "chk_requirement_quantity",
                () -> jdbc.update(INSERT, poLine.getPoLineId(), amount, utc, code, 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"source", "simulated"})
    void checksContextAndSource(String field) {
        expectConstraint(3819, "chk_requirement_" + field, () -> jdbc.update(INSERT, poLine.getPoLineId(), 1, utc,
                field.equals("source") ? " " : code, field.equals("simulated") ? 2 : 1));
    }

    @Test
    void rejectsZeroLine() {
        expectZeroRejected("chk_requirement_po_line_positive", "fk_production_requirement_po_line",
                () -> jdbc.update(INSERT, 0L, 1, utc, code, 1));
    }

    @Test
    void rejectsMissingLine() {
        assertThat(em.find(PurchaseOrderLine.class, Long.MAX_VALUE)).isNull();
        expectConstraint(1452, "fk_production_requirement_po_line",
                () -> jdbc.update(INSERT, Long.MAX_VALUE, 1, utc, code, 1));
    }
}
