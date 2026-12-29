package com.resolveai.evidence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import static com.resolveai.evidence.EvidenceRole.*;
import static com.resolveai.evidence.EvidenceSourceType.*;
import static com.resolveai.evidence.EvidenceValidityState.*;
import static org.assertj.core.api.Assertions.*;

import java.time.LocalDateTime;
import org.springframework.dao.InvalidDataAccessApiUsageException;

class EvidenceReferenceRepositoryIntegrationTest extends EvidenceTestSupport {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void roundTrip(boolean wide) {
        Long target = wide ? createIncident(null) : incident;
        var item = observation(target);
        Long id = refs.append(item);
        assertThat(id).isPositive();
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        String raw = jdbc.queryForObject("SELECT CAST(observed_at AS CHAR) FROM evidence_reference WHERE evidence_reference_id=?",
                String.class, id);
        assertThat(raw).matches(".*\\.[0-9]{3}");
        assertThat(item.observedAt()).isEqualTo(LocalDateTime.parse(raw.replace(' ', 'T')));
        em.clear();
        var stored = refs.findById(id).orElseThrow();
        assertThat(stored.observedAt()).isEqualTo(item.observedAt());
        assertThat(stored.incidentId()).isEqualTo(target);
        assertThat(stored.sourceType()).isEqualTo(PURCHASE_ORDER_LINE);
        assertThat(stored.sourceRecordId()).isEqualTo(line.getPoLineId().toString());
        assertThat(stored.role()).isEqualTo(ORDERED_QUANTITY);
        assertThat(stored.simulated()).isTrue();
        assertThat(stored.sourceLabel()).isEqualTo(code);
        assertThat(stored.validity()).isEqualTo(VALID);
    }

    @Test
    void typedLookupSeparatesIncidentsAndSources() {
        Long first = refs.append(observation(incident));
        refs.append(observation(createIncident(null)));
        String source = line.getPoLineId().toString();
        refs.append(new EvidenceReference(incident, PURCHASE_ORDER, source, ORDER_CONTEXT, code, true, UNASSESSED));
        refs.append(new EvidenceReference(incident, PURCHASE_ORDER_LINE, Long.toString(line.getPoLineId() + 1),
                ORDERED_QUANTITY, code, true, UNASSESSED));
        assertThat(refs.findByIncidentId(incident, 0, 100)).hasSize(3);
        assertThat(refs.findBySource(PURCHASE_ORDER_LINE, source, incident, 0, 100))
                .extracting(EvidenceReference::id).containsExactly(first);
    }

    @Test
    void tiedObservationsRemainIndependentAcrossPagesAndInclusiveCutoffs() {
        jdbc.update("""
                INSERT INTO evidence_reference (delivery_incident_id,source_type,source_record_id,
                    evidence_role,source_label,is_simulated,validity_state,observed_at)
                VALUES (?, 'PURCHASE_ORDER','1','ORDER_CONTEXT',?,1,'VALID','2026-01-01 01:00:00.123'),
                       (?, 'PURCHASE_ORDER','1','ORDER_CONTEXT',?,1,'CONFLICTING','2026-01-01 01:00:00.123'),
                       (?, 'PURCHASE_ORDER','1','ORDER_CONTEXT',?,1,'INSUFFICIENT','2026-01-01 01:00:00.122')
                """, incident, code, incident, code, incident, code);
        var cutoff = LocalDateTime.parse("2026-01-01T01:00:00.123");
        var rows = refs.findByIncidentIdObservedThrough(incident, cutoff, 0, 100);
        assertThat(rows).extracting(EvidenceReference::validity).containsExactly(INSUFFICIENT, VALID, CONFLICTING);
        assertThat(rows.get(1).id()).isLessThan(rows.get(2).id());
        assertThat(refs.findByIncidentIdObservedThrough(incident, cutoff.minusNanos(1000000), 0, 100)).hasSize(1);
        assertThat(refs.findByIncidentId(incident, 1, 2)).containsExactly(rows.get(2));
        assertThatThrownBy(rows::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest
    @EnumSource(EvidenceValidityState.class)
    void repeatedReference(EvidenceValidityState state) {
        for (int i = 0; i < 2; i++) {
            refs.append(new EvidenceReference(incident, PURCHASE_ORDER, order.getPurchaseOrderId().toString(),
                    ORDER_CONTEXT, code, true, state));
        }
        em.clear();
        assertThat(refs.findByIncidentId(incident, 0, 10)).extracting(EvidenceReference::validity)
                .containsExactly(state, state);
    }

    @Test
    void cannotMergeExisting() {
        var item = observation(incident);
        refs.append(item);
        em.clear();
        assertThatThrownBy(() -> refs.append(item)).isInstanceOfAny(
                IllegalArgumentException.class, InvalidDataAccessApiUsageException.class)
                .hasMessageContaining("fresh evidence");
    }
}
