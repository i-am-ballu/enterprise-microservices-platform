package com.resolveai.incident.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Modifier;
import java.util.Arrays;

import static com.resolveai.incident.entity.DeliveryIncidentType.PARTIAL_DELIVERY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class DeliveryIncidentTest {
    private final BusinessCase parent = new BusinessCase("A", "Issue", 1L);

    DeliveryIncidentTest() {
        setField(parent, "businessCaseId", 2L);
    }

    private DeliveryIncident incident(Long line) {
        return new DeliveryIncident(parent, 3L, line, PARTIAL_DELIVERY);
    }

    @Test
    void preservesLineScope() {
        var item = incident(4L);
        assertThat(item.getBusinessCase()).isSameAs(parent);
        assertThat(item.getPurchaseOrderId()).isEqualTo(3L);
        assertThat(item.getPoLineId()).isEqualTo(4L);
        assertThat(item.getIncidentType()).isEqualTo(PARTIAL_DELIVERY);
    }

    @Test
    void allowsOrderWideScope() {
        assertThat(incident(null).getPoLineId()).isNull();
    }

    @Test
    void rejectsMissingCase() {
        assertThatIllegalArgumentException().isThrownBy(() -> new DeliveryIncident(null, 3L, null, PARTIAL_DELIVERY));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsInvalidCaseId(Long id) {
        setField(parent, "businessCaseId", id);
        assertThatIllegalArgumentException().isThrownBy(() -> incident(null));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsInvalidOrderId(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> new DeliveryIncident(parent, id, null, PARTIAL_DELIVERY));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void rejectsInvalidLineId(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> incident(id));
    }

    @Test
    void requiresType() {
        assertThatIllegalArgumentException().isThrownBy(() -> new DeliveryIncident(parent, 3L, null, null));
    }

    @Test
    void startsOpenAndUnassessed() {
        var item = incident(null);
        assertThat(item.getStatus()).isEqualTo(DeliveryIncidentStatus.OPEN);
        assertThat(item.getPriority()).isEqualTo(IncidentPriority.UNASSESSED);
    }

    @Test
    void startsWithoutResolutionOrGeneratedTimestamps() {
        var item = incident(4L);
        assertThat(item.getDetectedAt()).isNull();
        assertThat(item.getResolvedAt()).isNull();
        assertThat(item.getResolutionSummary()).isNull();
    }

    @ParameterizedTest
    @ValueSource(classes = {BusinessCase.class, DeliveryIncident.class})
    void exposesNoPublicMutationOperations(Class<?> type) {
        assertThat(Arrays.stream(type.getDeclaredMethods()).filter(m -> Modifier.isPublic(m.getModifiers())))
                .allMatch(m -> m.getName().startsWith("get") && m.getParameterCount() == 0);
    }
}
