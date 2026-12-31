package com.resolveai.evidence;

import com.resolveai.procurement.assessment.DeliverySourceValidator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** Recheck the original links independently of today's claim or eligible GRN set. */
@Service
public class IncidentImpactEvidence {
    private final EvidenceReferenceRepository references;
    private final DeliverySourceValidator validator;
    private final IncidentEvidenceRecorder recorder;

    IncidentImpactEvidence(EvidenceReferenceRepository references, DeliverySourceValidator validator,
                           IncidentEvidenceRecorder recorder) {
        this.references = references;
        this.validator = validator;
        this.recorder = recorder;
    }

    @Transactional(readOnly = true, propagation = Propagation.MANDATORY)
    public List<Long> verifiedIds(long incident, long order, long line, boolean simulated) {
        var ids = new ArrayList<Long>();
        var contributors = new ArrayList<Long>();
        long claim = 0;
        for (int page = 0; ; page++) {
            var rows = references.findByIncidentId(incident, page, 100);
            for (var row : rows) {
                ids.add(row.id());
                long id = Long.parseLong(EvidenceReference.canonical(row.sourceRecordId()));
                if (row.sourceType() == EvidenceSourceType.GOODS_RECEIPT_LINE) contributors.add(id);
                if (row.sourceType() == EvidenceSourceType.SUPPLIER_CONFIRMATION) claim = id;
            }
            if (rows.size() < 100) break;
        }
        var scope = validator.validate(order, line, claim, contributors);
        if (scope.simulated() != simulated) throw new IllegalStateException("Incident provenance mismatch");
        recorder.verify(incident, scope);
        return List.copyOf(ids);
    }
}
