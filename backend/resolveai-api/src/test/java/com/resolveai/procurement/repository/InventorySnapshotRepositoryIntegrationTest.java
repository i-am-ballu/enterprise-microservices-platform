package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.InventorySnapshot;
import com.resolveai.procurement.entity.Product;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InventorySnapshotRepositoryIntegrationTest extends ProductionEvidenceTestSupport {
    private static final String INSERT = """
            INSERT INTO inventory_snapshot
              (product_id, usable_quantity, unit_of_measure, snapshot_at, source_reference, is_simulated)
            VALUES (?, ?, ?, ?, ?, ?)
            """;

    private List<InventorySnapshot> candidates(LocalDateTime effective, LocalDateTime known) {
        return snapshots.findCandidatesAtOrBefore(product.getProductId(), true, effective, known);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.0001", "999999999999999.9999"})
    void distinguishesMissingFromMeasuredStockAndChecksUtc(String value) {
        assertThat(snapshots.findHistoryByProductAndContext(product.getProductId(), true)).isEmpty();
        var saved = stock(value, at);
        reload();
        Long id = saved.getInventorySnapshotId();
        assertThat(id).isPositive();
        var stored = snapshots.findById(id).orElseThrow();
        assertThat(stored.getUsableQuantity()).isEqualTo(new BigDecimal(value).setScale(4));
        assertThat(saved.getSnapshotAt()).isEqualTo(utc);
        verifyStoredTimes("""
                SELECT CAST(recorded_at AS CHAR), CAST(snapshot_at AS CHAR)
                FROM inventory_snapshot WHERE inventory_snapshot_id = ?
                """, id, saved.getRecordedAt(), stored.getRecordedAt(), stored.getSnapshotAt());
        assertThat(candidates(utc, stored.getRecordedAt())).containsExactly(stored);
        assertThat(candidates(utc.minusNanos(1_000_000), stored.getRecordedAt())).isEmpty();
        assertThat(candidates(utc, stored.getRecordedAt().minusNanos(1_000_000))).isEmpty();
    }

    @Test
    void selectsLatestEligibleTimeAndAllKnownConflictsWithoutLeakingLateReports() {
        // Fixed transactional timestamps make knowledge boundaries deterministic.
        String sql = """
                INSERT INTO inventory_snapshot
                  (product_id, usable_quantity, unit_of_measure, snapshot_at, recorded_at, source_reference, is_simulated)
                VALUES (?, ?, 'KG', ?, ?, ?, 1)
                """;
        Long id = product.getProductId();
        jdbc.update(sql, id, 100, utc.minusDays(1), utc, code);
        jdbc.update(sql, id, 200, utc, utc.plusDays(1), code);
        jdbc.update(sql, id, 300, utc, utc.plusDays(2), code);
        jdbc.update(sql, id, 400, utc.plusDays(1), utc.plusDays(3), code);
        reload();
        assertThat(candidates(utc, utc)).extracting(InventorySnapshot::getUsableQuantity)
                .containsExactly(new BigDecimal("100.0000"));
        assertThat(candidates(utc, utc.plusDays(1))).extracting(InventorySnapshot::getUsableQuantity)
                .containsExactly(new BigDecimal("200.0000"));
        assertThat(candidates(utc, utc.plusDays(3))).extracting(InventorySnapshot::getUsableQuantity)
                .containsExactly(new BigDecimal("200.0000"), new BigDecimal("300.0000"));
        assertThat(candidates(utc.plusDays(1), utc.plusDays(3))).extracting(InventorySnapshot::getUsableQuantity)
                .containsExactly(new BigDecimal("400.0000"));
        assertThat(snapshots.findByProductAndSourceReference(id, code)).hasSize(4);
        assertThat(snapshots.findCandidatesAtOrBefore(id, false, utc, utc.plusDays(3))).isEmpty();
    }

    @Test
    void isolatesProductsAndRetainsHistoricalUnit() {
        var other = new Product(code + "-B", "Other", "KG", true, true);
        em.persist(other);
        snapshots.save(new InventorySnapshot(other, BigDecimal.ONE, "KG", at, code, true));
        stock("700", at);
        reload();
        jdbc.update("UPDATE product SET active = 0, unit_of_measure = 'EA' WHERE product_id = ?", product.getProductId());
        var history = snapshots.findHistoryByProductAndContext(product.getProductId(), true);
        assertThat(history).singleElement().satisfies(s -> {
            assertThat(s.getUnitOfMeasure()).isEqualTo("KG");
            assertThat(s.getProduct().isActive()).isFalse();
        });
        assertThat(candidates(utc, history.getFirst().getRecordedAt())).containsExactlyElementsOf(history);
    }

    @ParameterizedTest
    @ValueSource(strings = {"usable_quantity", "unit", "source", "simulated"})
    void enforcesSnapshotChecks(String field) {
        expectConstraint(3819, "chk_inventory_" + field, () -> jdbc.update(INSERT, product.getProductId(),
                field.equals("usable_quantity") ? -1 : 0, field.equals("unit") ? " " : "KG", utc,
                field.equals("source") ? " " : code, field.equals("simulated") ? 2 : 1));
    }

    @Test
    void rejectsZeroProduct() {
        expectZeroRejected("chk_inventory_product_positive", "fk_inventory_snapshot_product",
                () -> jdbc.update(INSERT, 0L, 1, "KG", utc, code, 1));
    }

    @Test
    void rejectsMissingProduct() {
        assertThat(em.find(Product.class, Long.MAX_VALUE)).isNull();
        expectConstraint(1452, "fk_inventory_snapshot_product",
                () -> jdbc.update(INSERT, Long.MAX_VALUE, 1, "KG", utc, code, 1));
    }
}
