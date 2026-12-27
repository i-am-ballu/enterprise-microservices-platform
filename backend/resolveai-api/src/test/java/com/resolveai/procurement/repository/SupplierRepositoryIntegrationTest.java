package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SupplierRepositoryIntegrationTest extends ProcurementTestSupport {

    @Autowired
    SupplierRepository records;

    @Test
    void persistsAndRetainsInactiveHistory() {
        assertThat(records.existsBySupplierCode(code)).isFalse();
        var saved = records.save(new Supplier(" " + code + " ", " MiXeD ", true, true));
        Long id = saved.getSupplierId();
        assertThat(id).isPositive();
        verifyTimestamps("supplier", saved.getCreatedAt(), saved.getUpdatedAt());
        assertStoredTimes("supplier", id, saved.getCreatedAt(), saved.getUpdatedAt());
        reload();

        var record = records.findBySupplierCodeAndActiveTrue(code).orElseThrow();
        assertThat(record.getSupplierId()).isEqualTo(id);
        assertThat(record.getName()).isEqualTo("MiXeD");
        assertThat(record.isSimulated()).isTrue();
        assertThat(record.getCreatedAt()).isEqualTo(saved.getCreatedAt());

        // Give the fixture a distinct previous timestamp even on a sub-millisecond update.
        LocalDateTime previous = record.getCreatedAt().minusSeconds(1);
        jdbc.update("UPDATE supplier SET updated_at = ? WHERE supplier_id = ?", previous, id);
        assertStoredTimes("supplier", id, saved.getCreatedAt(), previous);
        em.refresh(record);
        assertThat(record.getUpdatedAt()).isEqualTo(previous);
        record.deactivate();
        reload();

        assertStoredTimes("supplier", id, record.getCreatedAt(), record.getUpdatedAt());
        var historical = records.findById(id).orElseThrow();
        assertThat(historical.isActive()).isFalse();
        assertThat(historical.getUpdatedAt()).isAfter(previous);
        assertThat(historical.getUpdatedAt()).isEqualTo(record.getUpdatedAt());
        assertThat(historical.getUpdatedAt().getNano() % 1_000_000).isZero();
        assertThat(historical.getCreatedAt()).isEqualTo(saved.getCreatedAt());
        assertThat(records.existsBySupplierCode(code)).isTrue();
        assertThat(records.findBySupplierCode(code)).isPresent();
        assertThat(records.findBySupplierCodeAndActiveTrue(code)).isEmpty();
    }

    @Test
    void rejectsDuplicateNormalizedCode() {
        records.save(new Supplier(code, " MiXeD ", true, true));
        reload();
        assertThatThrownBy(() -> records.save(new Supplier(" " + code + " ", " MiXeD ", true, true)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_supplier_code");
    }

    @ParameterizedTest
    @CsvSource({
            "code, 'Valid', 1, 1",
            "name, ' ', 1, 1",
            "active, 'Valid', 2, 1",
            "simulated, 'Valid', 1, 2"
    })
    void rejectsInvalidValuesEvenOutsideJpa(String field, String name, int active, int simulated) {
        String businessCode = field.equals("code") ? " " : code;
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO supplier (supplier_code, name, active, is_simulated)
                VALUES (?, ?, ?, ?)
                """, businessCode, name, active, simulated))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("chk_supplier_" + field);
    }

    @Test
    void requiresExplicitSimulationFlag() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO supplier (supplier_code, name, active, is_simulated) VALUES (?, 'Part', 1, NULL)", code))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("is_simulated");
    }
}
