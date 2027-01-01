package com.resolveai.evidence;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Service
public class IncidentReferences {
    private final EvidenceReferenceRepository references;

    IncidentReferences(EvidenceReferenceRepository references) {
        this.references = references;
    }

    public record Link(String evidenceId, String sourceType, String sourceId, String role,
                       Instant observedAt, String validity, boolean simulated) {}

    @Transactional(readOnly = true, propagation = Propagation.MANDATORY)
    public List<Link> read(long incident, List<Long> verified) {
        var links = new ArrayList<Link>();
        for (int page = 0; ; page++) {
            var rows = references.findByIncidentId(incident, page, 100);
            for (var row : rows) {
                if (links.size() >= verified.size() || !verified.get(links.size()).equals(row.id())) {
                    throw new IllegalStateException("Unexpected evidence");
                }
                links.add(new Link(row.id().toString(), row.sourceType().name(), row.sourceRecordId(),
                        row.role().name(), row.observedAt().toInstant(ZoneOffset.UTC), row.validity().name(), row.simulated()));
            }
            if (rows.size() < 100) break;
        }
        if (verified.size() != links.size()) throw new IllegalStateException("Incomplete evidence");
        return List.copyOf(links);
    }
}
