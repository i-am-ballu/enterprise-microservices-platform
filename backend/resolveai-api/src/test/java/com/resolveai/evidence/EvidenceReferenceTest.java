package com.resolveai.evidence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import static com.resolveai.evidence.EvidenceRole.*;
import static com.resolveai.evidence.EvidenceSourceType.*;
import static com.resolveai.evidence.EvidenceValidityState.*;
import static org.assertj.core.api.Assertions.*;

class EvidenceReferenceTest {
    static String[] invalidIds() {
        return new String[]{"", "0", "-1", "01", "+1", " ", " 1", "1 ", "1\n", "1\t2", "a", "1.0",
                "1e3", "١", "１", "9223372036854775808", "10000000000000000000", "9".repeat(100)};
    }

    private EvidenceReference reference(Long incident, String source, String label, Boolean simulation) {
        return new EvidenceReference(incident, PURCHASE_ORDER, source, ORDER_CONTEXT, label, simulation, UNASSESSED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void explicitContext(boolean simulation) {
        var item = reference(1L, "9223372036854775807", "  PO a B  ", simulation);
        assertThat(item.simulated()).isEqualTo(simulation);
        assertThat(item.sourceRecordId()).isEqualTo(Long.toString(Long.MAX_VALUE));
        assertThat(item.incidentId()).isOne();
        assertThat(item.sourceLabel()).isEqualTo("PO a B");
        assertThat(item.validity()).isEqualTo(UNASSESSED);
        assertThat(item.observedAt()).isNull();
        assertThat(item.id()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidIncident(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> reference(id, "1", "PO", true));
    }

    @ParameterizedTest
    @NullSource
    @MethodSource("invalidIds")
    void invalidSource(String id) {
        assertThatIllegalArgumentException().isThrownBy(() -> reference(1L, id, "PO", true));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "a\nb", "\tlabel", "a\u007fb"})
    void invalidLabel(String label) {
        assertThatIllegalArgumentException().isThrownBy(() -> reference(1L, "1", label, true));
    }

    @Test
    void labelBoundary() {
        String label = "📦".repeat(255);
        assertThat(reference(1L, "1", label, true).sourceLabel()).isEqualTo(label);
        assertThatIllegalArgumentException().isThrownBy(() -> reference(1L, "1", label + "a", true));
    }

    @Test
    void requiredMetadata() {
        assertThatIllegalArgumentException().isThrownBy(() -> reference(1L, "1", "PO", null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new EvidenceReference(1L, null, "1", ORDER_CONTEXT, "PO", true, VALID));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new EvidenceReference(1L, PURCHASE_ORDER, "1", null, "PO", true, VALID));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new EvidenceReference(1L, PURCHASE_ORDER, "1", ORDER_CONTEXT, "PO", true, null));
    }

    @Test
    void immutableSurface() {
        assertThat(EvidenceReference.class.isAnnotationPresent(org.hibernate.annotations.Immutable.class)).isTrue();
        assertThat(EvidenceReference.class.getDeclaredMethods()).noneMatch(m -> m.getName().startsWith("set"));
    }
}
