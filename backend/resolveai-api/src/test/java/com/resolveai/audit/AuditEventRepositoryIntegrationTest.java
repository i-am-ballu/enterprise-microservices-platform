package com.resolveai.audit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.InvalidDataAccessApiUsageException;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.*;

class AuditEventRepositoryIntegrationTest extends AuditTestSupport {
    @Test
    void roundTripAndRawUtcTime() {
        Long id = recorder.recordMandatory(command());
        assertThat(id).isPositive();
        var event = events.findById(id).orElseThrow();
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        String raw = jdbc.queryForObject("SELECT CAST(occurred_at AS CHAR) FROM audit_event WHERE audit_event_id=?",
                String.class, id);
        assertThat(raw).matches(".*\\.[0-9]{3}");
        assertThat(event.getOccurredAt()).isEqualTo(LocalDateTime.parse(raw.replace(' ', 'T')));
        em.clear();
        var stored = events.findById(id).orElseThrow();
        assertThat(stored.getOccurredAt()).isEqualTo(event.getOccurredAt());
        assertThat(stored.getActorUserId()).isEqualTo(user);
        assertThat(stored.getActorType()).isEqualTo(AuditActorType.USER);
        assertThat(stored.getBusinessCaseId()).isEqualTo(caseId);
        assertThat(stored.getSourceReference()).isEqualTo("BUSINESS_CASE:" + caseId);
        assertThat(stored.getEntityId()).isEqualTo(caseId);
        assertThat(stored.getAction()).isEqualTo(AuditAction.BUSINESS_CASE_CREATED);
        assertThat(stored.getOutcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(stored.getCorrelationId()).isEqualTo(code);
    }

    @Test
    void deactivationPreservesHistoryAndScopes() {
        Long id = recorder.recordMandatory(command());
        jdbc.update("UPDATE app_user SET active=0 WHERE user_id=?", user);
        em.clear();
        assertThat(events.byCase(caseId, 0, 10)).extracting(AuditEvent::getAuditEventId).containsExactly(id);
        assertThat(events.byActor(user, 0, 10)).extracting(AuditEvent::getAuditEventId).containsExactly(id);
        assertThat(events.byEntity(AuditEntityType.BUSINESS_CASE, caseId, 0, 10))
                .extracting(AuditEvent::getAuditEventId).containsExactly(id);
        assertThat(events.byEntity(AuditEntityType.DELIVERY_INCIDENT, caseId, 0, 10)).isEmpty();
    }

    @Test
    void tiesAndSharedCorrelationUseIdOnlyAsTieBreaker() {
        // Fixture timestamps force a tie and a later insert with an earlier event time.
        for (int second : new int[]{2, 2, 1}) {
            jdbc.update("""
                    INSERT INTO audit_event (actor_type,action_type,entity_type,entity_id,occurred_at,
                        outcome,correlation_id) VALUES ('SYSTEM','GOODS_RECEIPT_RECORDED',
                        'GOODS_RECEIPT_NOTE',?,?,'SUCCESS',?)
                    """, second, LocalDateTime.of(2026, 1, 1, 0, 0, second), code);
        }
        var ids = jdbc.queryForList("SELECT audit_event_id FROM audit_event WHERE correlation_id=? ORDER BY audit_event_id",
                Long.class, code);
        assertThat(events.byCorrelation(correlation, 0, 2)).extracting(AuditEvent::getAuditEventId)
                .containsExactly(ids.get(2), ids.get(0));
        assertThat(events.byCorrelation(correlation, 1, 2)).extracting(AuditEvent::getAuditEventId)
                .containsExactly(ids.get(1));
        assertThat(events.byCorrelation(correlation, 2, 2)).isEmpty();
    }

    @Test
    void correlationDoesNotDeduplicate() {
        Long first = recorder.recordMandatory(command());
        Long second = recorder.recordMandatory(command());
        assertThat(first).isNotEqualTo(second);
        assertThat(events.byCorrelation(correlation, 0, 100)).extracting(AuditEvent::getAuditEventId)
                .containsExactlyInAnyOrder(first, second);
    }

    @Test
    void cannotAppendExistingEntityAgain() {
        var saved = events.findById(recorder.recordMandatory(command())).orElseThrow();
        assertThatThrownBy(() -> events.append(saved)).isInstanceOfAny(
                IllegalArgumentException.class, InvalidDataAccessApiUsageException.class)
                .hasMessageContaining("Only new audit events");
    }

    @ParameterizedTest
    @CsvSource({"-1,1", "0,0", "0,101", "2147483647,100"})
    void refusesUnsafePages(int page, int size) {
        assertThatThrownBy(() -> events.byCase(caseId, page, size))
                .isInstanceOfAny(IllegalArgumentException.class, InvalidDataAccessApiUsageException.class)
                .hasMessageContaining("Invalid audit page");
    }
}
