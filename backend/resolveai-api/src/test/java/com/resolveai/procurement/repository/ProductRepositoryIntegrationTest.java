package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.Product;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductRepositoryIntegrationTest extends ProcurementTestSupport {

    @Autowired
    ProductRepository records;

    @Test
    void persistsAndRetainsInactiveHistory() {
        assertThat(records.existsByProductCode(code)).isFalse();
        var saved = records.save(new Product(" " + code + " ", " MiXeD ", " kg ", true, true));
        Long id = saved.getProductId();
        assertThat(id).isPositive();
        verifyTimestamps("product", saved.getCreatedAt(), saved.getUpdatedAt());
        assertStoredTimes("product", id, saved.getCreatedAt(), saved.getUpdatedAt());
        reload();

        var record = records.findByProductCodeAndActiveTrue(code).orElseThrow();
        assertThat(record.getProductId()).isEqualTo(id);
        assertThat(record.getDescription()).isEqualTo("MiXeD");
        assertThat(record.getUnitOfMeasure()).isEqualTo("KG");
        assertThat(record.isSimulated()).isTrue();
        assertThat(record.getCreatedAt()).isEqualTo(saved.getCreatedAt());

        // Give the fixture a distinct previous timestamp even on a sub-millisecond update.
        LocalDateTime previous = record.getCreatedAt().minusSeconds(1);
        jdbc.update("UPDATE product SET updated_at = ? WHERE product_id = ?", previous, id);
        assertStoredTimes("product", id, saved.getCreatedAt(), previous);
        em.refresh(record);
        assertThat(record.getUpdatedAt()).isEqualTo(previous);
        record.deactivate();
        reload();

        assertStoredTimes("product", id, record.getCreatedAt(), record.getUpdatedAt());
        var historical = records.findById(id).orElseThrow();
        assertThat(historical.isActive()).isFalse();
        assertThat(historical.getUpdatedAt()).isAfter(previous);
        assertThat(historical.getUpdatedAt()).isEqualTo(record.getUpdatedAt());
        assertThat(historical.getUpdatedAt().getNano() % 1_000_000).isZero();
        assertThat(historical.getCreatedAt()).isEqualTo(saved.getCreatedAt());
        assertThat(records.existsByProductCode(code)).isTrue();
        assertThat(records.findByProductCode(code)).isPresent();
        assertThat(records.findByProductCodeAndActiveTrue(code)).isEmpty();
    }

    @Test
    void rejectsDuplicateNormalizedCode() {
        records.save(new Product(code, " MiXeD ", " kg ", true, true));
        reload();
        assertThatThrownBy(() -> records.save(new Product(" " + code + " ", " MiXeD ", " kg ", true, true)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_product_code");
    }

    @ParameterizedTest
    @CsvSource({
            "code, 'Valid', 'Valid', 1, 1",
            "description, ' ', 'Valid', 1, 1",
            "unit_of_measure, 'Valid', ' ', 1, 1",
            "active, 'Valid', 'Valid', 2, 1",
            "simulated, 'Valid', 'Valid', 1, 2"
    })
    void rejectsInvalidValuesEvenOutsideJpa(String field, String description, String unit, int active, int simulated) {
        String businessCode = field.equals("code") ? " " : code;
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO product (product_code, description, unit_of_measure, active, is_simulated)
                VALUES (?, ?, ?, ?, ?)
                """, businessCode, description, unit, active, simulated))
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("chk_product_" + field);
    }

    @Test
    void requiresExplicitSimulationFlag() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO product (product_code, description, unit_of_measure, active, is_simulated) VALUES (?, 'Part', 'KG', 1, NULL)", code))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("is_simulated");
    }
}
