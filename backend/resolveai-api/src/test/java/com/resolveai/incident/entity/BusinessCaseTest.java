package com.resolveai.incident.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class BusinessCaseTest {
    @Test
    void preservesCreatorAndLeavesGenerationToDatabase() {
        var item = new BusinessCase("BC-1", "First", Long.MAX_VALUE);
        assertThat(item.getCreatedByUserId()).isEqualTo(Long.MAX_VALUE);
        assertThat(item.getBusinessCaseId()).isNull();
        assertThat(item.getCreatedAt()).isNull();
    }

    @Test
    void startsOpen() {
        assertThat(new BusinessCase("A", "Issue", 1L).getStatus()).isEqualTo(BusinessCaseStatus.OPEN);
    }

    @Test
    void normalizesNumberAndPreservesTitleCase() {
        var item = new BusinessCase("  é-i / 01 ", "  Mixed  Case ", 1L);
        assertThat(item.getCaseNumber()).isEqualTo("É-I / 01");
        assertThat(item.getTitle()).isEqualTo("Mixed  Case");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " \t"})
    void requiresNumber(String number) {
        assertThatIllegalArgumentException().isThrownBy(() -> new BusinessCase(number, "Issue", 1L));
    }

    @Test
    void checksNumberAfterUppercaseExpansion() {
        assertThatIllegalArgumentException().isThrownBy(() -> new BusinessCase("ß".repeat(26), "Issue", 1L));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " \n"})
    void requiresTitle(String title) {
        assertThatIllegalArgumentException().isThrownBy(() -> new BusinessCase("A", title, 1L));
    }

    @Test
    void rejectsOversizedTitle() {
        assertThatIllegalArgumentException().isThrownBy(() -> new BusinessCase("A", "a".repeat(256), 1L));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void requiresPositiveCreator(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> new BusinessCase("A", "Issue", id));
    }

    @Test
    void acceptsExactNormalizedLimit() {
        assertThat(new BusinessCase("ß".repeat(25), "Issue", 1L).getCaseNumber()).isEqualTo("S".repeat(50));
    }

    @Test
    void countsUnicodeCodePoints() {
        String title = "📦".repeat(255);
        assertThat(new BusinessCase("A", title, 1L).getTitle()).isEqualTo(title);
    }
}
