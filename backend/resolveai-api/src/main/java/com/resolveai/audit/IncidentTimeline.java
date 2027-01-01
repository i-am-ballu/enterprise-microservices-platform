package com.resolveai.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/** Internal projection for an already authorized single-incident case. */
@Service
public class IncidentTimeline {
    private final AuditEventRepository events;

    IncidentTimeline(AuditEventRepository events) {
        this.events = events;
    }

    public record Event(String eventId, Instant occurredAt, String action, String outcome) {}

    @Transactional(readOnly = true, propagation = Propagation.MANDATORY)
    public List<Event> read(long caseId, long incidentId) {
        var result = new ArrayList<Event>();
        for (int page = 0; ; page++) {
            var rows = events.byCase(caseId, page, 100);
            for (var e : rows) {
                if ((e.getEntityType() == AuditEntityType.BUSINESS_CASE && e.getEntityId() == caseId)
                        || (e.getEntityType() == AuditEntityType.DELIVERY_INCIDENT && e.getEntityId() == incidentId)) {
                    result.add(new Event(e.getAuditEventId().toString(), e.getOccurredAt().toInstant(ZoneOffset.UTC),
                            e.getAction().name(), e.getOutcome().name()));
                }
            }
            if (rows.size() < 100) return List.copyOf(result);
        }
    }
}
