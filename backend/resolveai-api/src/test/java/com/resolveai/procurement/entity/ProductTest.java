package com.resolveai.procurement.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ProductTest {

    @Test
    void normalizesCodesAndPreservesTextCase() {
        var record = new Product("  it-123  ", " MiXeD ", " kg ", true, true);
        assertThat(record.getProductCode()).isEqualTo("IT-123");
        assertThat(record.getDescription()).isEqualTo("MiXeD");
        assertThat(record.getUnitOfMeasure()).isEqualTo("KG");
        assertThat(record.isSimulated()).isTrue();
        record.deactivate();
        assertThat(record.isActive()).isFalse();
        record.activate();
        assertThat(record.isActive()).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingFields(String invalid) {
        assertThatIllegalArgumentException().isThrownBy(() -> new Product(invalid, " MiXeD ", " kg ", true, true));
        assertThatIllegalArgumentException().isThrownBy(() -> new Product("A", invalid, " kg ", true, true));
    }

    @Test
    void validatesLengthsAfterUppercasingAndCountsUnicodeCharacters() {
        String code = "a".repeat(50);
        String text = "🔧".repeat(255);
        assertThat(new Product(code, text, " kg ", true, true).getDescription()).isEqualTo(text);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Product("a".repeat(49) + "ß", " MiXeD ", " kg ", true, true));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Product(code, text + "x", " kg ", true, true));
    }

    @Test
    void requiresAUnitWithinTheColumnLimit() {
        for (String unit : new String[]{null, "", "  ", "u".repeat(31)}) {
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new Product("P", "Part", unit, true, true));
        }
    }
}
