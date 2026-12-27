package com.resolveai.procurement.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SupplierTest {

    @Test
    void normalizesCodesAndPreservesTextCase() {
        var record = new Supplier("  it-123  ", " MiXeD ", true, true);
        assertThat(record.getSupplierCode()).isEqualTo("IT-123");
        assertThat(record.getName()).isEqualTo("MiXeD");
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
        assertThatIllegalArgumentException().isThrownBy(() -> new Supplier(invalid, " MiXeD ", true, true));
        assertThatIllegalArgumentException().isThrownBy(() -> new Supplier("A", invalid, true, true));
    }

    @Test
    void validatesLengthsAfterUppercasingAndCountsUnicodeCharacters() {
        String code = "a".repeat(50);
        String text = "🔧".repeat(150);
        assertThat(new Supplier(code, text, true, true).getName()).isEqualTo(text);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Supplier("a".repeat(49) + "ß", " MiXeD ", true, true));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Supplier(code, text + "x", true, true));
    }
}
