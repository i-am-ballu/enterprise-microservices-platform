package com.resolveai.incident.detection;

import com.resolveai.investigation.Investigation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** The impact service enforces creator authority and validates the physical transaction before reading. */
@Service
public class IncidentInvestigationService {
    private final IncidentImpactService impact;

    public IncidentInvestigationService(IncidentImpactService impact) {
        this.impact = impact;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Investigation investigate(long incidentId) {
        return Investigation.explain(impact.assess(incidentId));
    }
}
