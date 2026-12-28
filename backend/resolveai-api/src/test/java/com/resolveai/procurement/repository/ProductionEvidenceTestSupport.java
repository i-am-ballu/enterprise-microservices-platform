package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.InventorySnapshot;
import com.resolveai.procurement.entity.ProductionRequirement;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.transaction.AfterTransaction;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

abstract class ProductionEvidenceTestSupport extends ProcurementInvoiceTestSupport {
    @Autowired
    InventorySnapshotRepository snapshots;

    @Autowired
    ProductionRequirementRepository requirements;

    final OffsetDateTime at = OffsetDateTime.parse("2026-02-01T01:00:00.123+02:00");
    final LocalDateTime utc = LocalDateTime.parse("2026-01-31T23:00:00.123");

    InventorySnapshot stock(String amount, OffsetDateTime observed) {
        return snapshots.save(new InventorySnapshot(product, new BigDecimal(amount), "KG", observed, code, true));
    }

    ProductionRequirement demand(String amount, OffsetDateTime deadline) {
        return requirements.save(new ProductionRequirement(poLine, new BigDecimal(amount), deadline, code, true));
    }

    void verifyStoredTimes(String query, Long id, LocalDateTime generated, LocalDateTime reloaded,
                           LocalDateTime source) {
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        jdbc.queryForObject(query, (rs, row) -> {
            String recorded = rs.getString(1);
            assertThat(recorded).matches(".*\\.[0-9]{3}");
            assertThat(generated).isEqualTo(LocalDateTime.parse(recorded.replace(' ', 'T')));
            assertThat(reloaded).isEqualTo(generated);
            assertThat(source).isEqualTo(utc).isEqualTo(LocalDateTime.parse(rs.getString(2).replace(' ', 'T')));
            return true;
        }, id);
    }

    // Either named check can be evaluated first for a zero FK, depending on server version.
    static void expectZeroRejected(String check, String fk, Runnable insert) {
        var failure = catchThrowableOfType(DataAccessException.class, insert::run);
        assertThat(failure).isNotNull();
        assertThat(failure.getMostSpecificCause()).isInstanceOfSatisfying(SQLException.class, sql -> {
            assertThat(sql.getErrorCode()).isIn(3819, 1452);
            assertThat(sql.getMessage()).containsPattern("\\b" + (sql.getErrorCode() == 3819 ? check : fk) + "\\b");
        });
    }

    @AfterTransaction
    void verifyEvidenceRollback() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inventory_snapshot WHERE product_id = ?",
                Integer.class, product.getProductId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM production_requirement WHERE po_line_id = ?",
                Integer.class, poLine.getPoLineId())).isZero();
    }
}
