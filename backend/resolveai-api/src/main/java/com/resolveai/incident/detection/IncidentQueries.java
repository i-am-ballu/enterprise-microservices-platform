package com.resolveai.incident.detection;

import com.resolveai.audit.IncidentTimeline;
import com.resolveai.evidence.IncidentReferences;
import com.resolveai.identity.service.IdentityService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static com.resolveai.incident.detection.IncidentViews.*;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class IncidentQueries {
    // Scope the projection before LIMIT and before loading any child resources.
    private static final String OWNED = """
            SELECT i.delivery_incident_id,i.business_case_id,i.purchase_order_id,i.po_line_id,
                   i.incident_type,i.status,i.priority,i.detected_at,p.is_simulated
            FROM delivery_incident i JOIN business_case c ON c.business_case_id=i.business_case_id
            JOIN purchase_order p ON p.purchase_order_id=i.purchase_order_id
            WHERE c.created_by_user_id=? AND c.status='OPEN' AND i.status='OPEN'
              AND i.incident_type='PARTIAL_DELIVERY' AND i.po_line_id IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM delivery_incident x WHERE x.delivery_incident_id<>i.delivery_incident_id
                AND (x.business_case_id=i.business_case_id OR (x.purchase_order_id=i.purchase_order_id
                AND (x.po_line_id IS NULL OR x.po_line_id=i.po_line_id))))
            """;
    private static final RowMapper<Summary> SUMMARY = (rs, index) -> new Summary(
            rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
            rs.getString(6), rs.getString(7), rs.getObject(8, LocalDateTime.class).toInstant(ZoneOffset.UTC),
            rs.getBoolean(9));

    private final JdbcTemplate jdbc;
    private final IdentityService identity;
    private final IncidentImpactService assessments;
    private final IncidentInvestigationService investigations;
    private final IncidentReferences references;
    private final IncidentTimeline timeline;

    public IncidentQueries(JdbcTemplate jdbc, IdentityService identity, IncidentImpactService assessments,
                           IncidentInvestigationService investigations, IncidentReferences references,
                           IncidentTimeline timeline) {
        this.jdbc = jdbc;
        this.identity = identity;
        this.assessments = assessments;
        this.investigations = investigations;
        this.references = references;
        this.timeline = timeline;
    }

    public static final class NotVisible extends RuntimeException {}

    private long reader() {
        long actor = IncidentCreationPolicy.actor();
        IncidentImpactService.requireReader(actor, identity, jdbc);
        return actor;
    }

    public Page list(int page, int size) {
        if (page < 0 || page > 10000 || size < 1 || size > 100) throw new IllegalArgumentException("Invalid page");
        var rows = jdbc.query(OWNED + " ORDER BY i.detected_at DESC,i.delivery_incident_id DESC LIMIT ? OFFSET ?",
                SUMMARY, reader(), size + 1, page * size);
        return new Page(page, size, rows.size() > size, rows.subList(0, Math.min(size, rows.size())));
    }

    private Summary owned(long id) {
        return jdbc.query(OWNED + " AND i.delivery_incident_id=?", SUMMARY, reader(), id)
                .stream().findFirst().orElseThrow(NotVisible::new);
    }

    public Detail detail(long id) {
        var row = owned(id);
        var a = assessments.assess(id);
        return new Detail(row, context(a), a.evidenceIds().size());
    }

    public Evidence evidence(long id) {
        owned(id);
        var a = assessments.assess(id);
        return new Evidence(context(a), references.read(id, a.evidenceIds()));
    }

    public Discrepancy discrepancy(long id) {
        owned(id);
        return IncidentViews.discrepancy(assessments.assessPosition(id));
    }

    public Impact impact(long id) {
        owned(id);
        return IncidentViews.impact(assessments.assess(id));
    }

    public Findings investigation(long id) {
        owned(id);
        return IncidentViews.investigation(investigations.investigate(id));
    }

    public Timeline audit(long id) {
        owned(id);
        var a = assessments.assess(id);
        return new Timeline(context(a), timeline.read(a.caseId(), id));
    }
}
