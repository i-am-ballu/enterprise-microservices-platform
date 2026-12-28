package com.resolveai.procurement.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class ProductionRequirementTest {
    private final OffsetDateTime at = OffsetDateTime.parse("2026-01-01T01:00:00.123+02:00");
    private final Product product = new Product("P", "Part", "KG", true, true);
    private final PurchaseOrder order = new PurchaseOrder("PO", new Supplier("S", "Supplier", true, true),
            1L, LocalDate.of(2026, 1, 15), true);
    private final PurchaseOrderLine line = new PurchaseOrderLine(order, 1, product, BigDecimal.TEN);

    ProductionRequirementTest() {
        setField(line, "poLineId", 1L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0001", "900.00000", "999999999999999.9999"})
    void keepsExactQuantityAndHistoricalContext(String input) {
        var quantity = new BigDecimal(input);
        var evidence = new ProductionRequirement(line, quantity, at, " Report/A ", true);
        setField(product, "unitOfMeasure", "EA");
        setField(product, "active", false);
        assertThat(evidence.getRequiredQuantity()).isEqualTo(quantity.setScale(4));
        assertThat(evidence.getUnitOfMeasure()).isEqualTo("KG");
        assertThat(evidence.getSourceReference()).isEqualTo("Report/A");
        assertThat(evidence.getRequiredBy()).isEqualTo("2025-12-31T23:00:00.123");
        assertThat(evidence.isSimulated()).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-0.0001", "0.00001", "1.00001", "1000000000000000", "1E+999999"})
    void rejectsInvalidQuantity(String input) {
        var quantity = input == null ? null : new BigDecimal(input);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProductionRequirement(line, quantity, at, " Report/A ", true));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsUnpersistedOrNonpositiveTarget(Long id) {
        setField(line, "poLineId", id);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProductionRequirement(line, BigDecimal.ONE, at, " Report/A ", true));
    }

    @Test
    void rejectsMissingTargetAndWrongContext() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProductionRequirement(null, BigDecimal.ONE, at, " Report/A ", true));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProductionRequirement(line, BigDecimal.ONE, at, " Report/A ", false));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"2026-01-01T00:00:00.000001Z", "1000-01-01T00:00:00+01:00", "9999-12-31T23:59:59-01:00"})
    void rejectsMissingOrUnrepresentableTime(String input) {
        var time = input == null ? null : OffsetDateTime.parse(input);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ProductionRequirement(line, BigDecimal.ONE, time, " Report/A ", true));
    }

    @Test
    void requiresTraceableSource() {
        for (String source : new String[]{null, " ", "x".repeat(256)}) {
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new ProductionRequirement(line, BigDecimal.ONE, at, source, true));
        }
    }
}
