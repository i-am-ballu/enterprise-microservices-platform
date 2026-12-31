package com.resolveai.audit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

@Service
public class IncidentAuditLookup {
    private final JdbcTemplate jdbc;

    public IncidentAuditLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public void requireCreation(long businessCase, long incident, long creator, long line) {
        record Event(String action, String subject, long id, String correlation, boolean valid) {}
        var events = jdbc.query("""
                SELECT action_type,entity_type,entity_id,correlation_id,
                  (actor_type='USER' AND actor_user_id=? AND outcome='SUCCESS'
                    AND CAST(source_reference AS BINARY)=CAST(? AS BINARY)
                    AND CAST(details AS BINARY)=CAST(? AS BINARY)) AS valid
                FROM audit_event WHERE business_case_id=?
                AND action_type IN ('BUSINESS_CASE_CREATED','DELIVERY_INCIDENT_CREATED','INCIDENT_EVIDENCE_CORRELATED')
                """, (r, n) -> new Event(r.getString(1), r.getString(2), r.getLong(3), r.getString(4),
                r.getBoolean(5)), creator, "PURCHASE_ORDER_LINE:" + line, "reason=PARTIAL_DELIVERY", businessCase);
        if (events.size() != 3) throw new IllegalStateException("Incomplete creation audit");
        String correlation = events.getFirst().correlation();
        if (!UUID.fromString(correlation).toString().equals(correlation)
                || UUID.fromString(correlation).version() != 4
                || !Set.copyOf(events).equals(Set.of(
                new Event("BUSINESS_CASE_CREATED", "BUSINESS_CASE", businessCase, correlation, true),
                new Event("DELIVERY_INCIDENT_CREATED", "DELIVERY_INCIDENT", incident, correlation, true),
                new Event("INCIDENT_EVIDENCE_CORRELATED", "DELIVERY_INCIDENT", incident, correlation, true)))) {
            throw new IllegalStateException("Invalid creation audit");
        }
    }
}
