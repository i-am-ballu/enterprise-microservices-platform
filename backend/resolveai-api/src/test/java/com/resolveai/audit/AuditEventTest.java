package com.resolveai.audit;

import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.UUID;

import static com.resolveai.audit.AuditAction.*;
import static com.resolveai.audit.AuditActorType.*;
import static com.resolveai.audit.AuditEntityType.*;
import static org.assertj.core.api.Assertions.*;

class AuditEventTest {
    private final UUID correlation = AuditEventCommand.newCorrelationId();

    private AuditEvent event(Long caseId, AuditActorType actor, Long userId, Long entityId) {
        return new AuditEvent(new AuditEventCommand(caseId, actor, userId, DELIVERY_INCIDENT_CREATED,
                entityId, correlation, null, null));
    }

    @Test
    void preservesUserAndCase() {
        var event = event(2L, USER, 1L, Long.MAX_VALUE);
        assertThat(event.getActorType()).isEqualTo(USER);
        assertThat(event.getActorUserId()).isEqualTo(1L);
        assertThat(event.getBusinessCaseId()).isEqualTo(2L);
        assertThat(event.getEntityType()).isEqualTo(DELIVERY_INCIDENT);
        assertThat(event.getEntityId()).isEqualTo(Long.MAX_VALUE);
        assertThat(event.getOutcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(event.getAuditEventId()).isNull();
        assertThat(event.getOccurredAt()).isNull();
    }

    @Test
    void systemEventNeedsNoFabricatedUserOrCase() {
        var event = event(null, SYSTEM, null, 7L);
        assertThat(event.getActorUserId()).isNull();
        assertThat(event.getBusinessCaseId()).isNull();
        assertThat(event.getSourceReference()).isNull();
        assertThat(event.getDetails()).isNull();
        assertThat(event.getCorrelationId()).isEqualTo(correlation.toString());
        assertThat(correlation.version()).isEqualTo(4);
        assertThat(AuditEventCommand.newCorrelationId()).isNotEqualTo(correlation);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidUser(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> event(null, USER, id, 2L));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidTarget(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> event(null, USER, 1L, id));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void invalidCase(long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> event(id, SYSTEM, null, 2L));
    }

    @Test
    void rejectsSystemUser() {
        assertThatIllegalArgumentException().isThrownBy(() -> event(null, SYSTEM, 1L, 2L));
    }

    @Test
    void rejectsMissingActor() {
        assertThatIllegalArgumentException().isThrownBy(() -> event(null, null, null, 2L));
    }

    @Test
    void rejectsMissingAction() {
        assertThatIllegalArgumentException().isThrownBy(() -> new AuditEvent(
                new AuditEventCommand(null, SYSTEM, null, null, 1L, correlation, null, null)));
    }

    @Test
    void rejectsMissingCorrelation() {
        assertThatIllegalArgumentException().isThrownBy(() -> new AuditEvent(
                new AuditEventCommand(null, SYSTEM, null, GOODS_RECEIPT_RECORDED, 1L, null, null, null)));
    }

    @Test
    void rejectsDifferentCaseSubject() {
        assertThatIllegalArgumentException().isThrownBy(() -> new AuditEvent(
                new AuditEventCommand(1L, USER, 2L, BUSINESS_CASE_CREATED, 3L, correlation, null, null)));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidSourceId(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> new AuditEvent(
                new AuditEventCommand(null, SYSTEM, null, GOODS_RECEIPT_RECORDED, 1L, correlation,
                        new AuditEventCommand.Source(PURCHASE_ORDER, id), null)));
    }

    @Test
    void rejectsMissingSourceType() {
        assertThatIllegalArgumentException().isThrownBy(() -> new AuditEvent(
                new AuditEventCommand(null, SYSTEM, null, GOODS_RECEIPT_RECORDED, 1L, correlation,
                        new AuditEventCommand.Source(null, 1L), null)));
    }

    @ParameterizedTest
    @EnumSource(AuditEntityType.class)
    void allSourceCodesFitEvenAtLargestId(AuditEntityType type) {
        var event = new AuditEvent(new AuditEventCommand(2L, USER, 1L, BUSINESS_CASE_CREATED, 2L,
                correlation, new AuditEventCommand.Source(type, Long.MAX_VALUE), null));
        assertThat(event.getSourceReference()).isEqualTo(type.name() + ":" + Long.MAX_VALUE)
                .hasSizeLessThanOrEqualTo(255);
    }

    @ParameterizedTest
    @EnumSource(AuditEventCommand.Detail.class)
    void onlyStructuredDetails(AuditEventCommand.Detail reason) {
        var event = new AuditEvent(new AuditEventCommand(2L, USER, 1L, BUSINESS_CASE_CREATED, 2L,
                correlation, null, reason));
        assertThat(event.getDetails()).isEqualTo("reason=" + reason.name()).hasSizeLessThanOrEqualTo(128);
    }

    @ParameterizedTest
    @EnumSource(AuditAction.class)
    void actionDeterminesSubject(AuditAction action) {
        var event = new AuditEvent(new AuditEventCommand(1L, USER, 2L, action, 1L, correlation, null, null));
        assertThat(event.getAction().name()).hasSizeLessThanOrEqualTo(80);
        assertThat(event.getEntityType()).isEqualTo(action.subject());
        assertThat(event.getEntityType().name()).hasSizeLessThanOrEqualTo(64);
    }

    @Test
    void noFreeTextOrMutationSurface() {
        assertThat(AuditEvent.class.isAnnotationPresent(Immutable.class)).isTrue();
        assertThat(AuditEventCommand.class.isRecord()).isTrue();
        assertThat(Arrays.stream(AuditEventCommand.class.getRecordComponents()))
                .noneMatch(component -> component.getType() == String.class);
        assertThat(Arrays.stream(AuditEvent.class.getMethods())).noneMatch(m -> m.getName().startsWith("set"));
        assertThat(Arrays.stream(AuditEventRepository.class.getDeclaredMethods()))
                .noneMatch(m -> m.getName().matches("save.*|delete.*|update.*|findAll"));
    }
}
