package com.resolveai.evidence;

import com.resolveai.procurement.assessment.DeliverySources;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import static com.resolveai.evidence.EvidenceRole.*;
import static com.resolveai.evidence.EvidenceSourceType.*;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class IncidentEvidenceRecorder {
    private final EvidenceReferenceRepository references;

    public IncidentEvidenceRecorder(EvidenceReferenceRepository references) {
        this.references = references;
    }

    private record Link(EvidenceSourceType type, long id, EvidenceRole role) {}

    private static List<Link> links(DeliverySources sources, long claim, Set<Long> lines) {
        if (!sources.containsClaim(claim) || lines.isEmpty()) {
            throw new IllegalStateException("Missing delivery evidence");
        }
        var links = new ArrayList<Link>();
        links.add(new Link(PURCHASE_ORDER, sources.order(), ORDER_CONTEXT));
        links.add(new Link(PURCHASE_ORDER_LINE, sources.line(), ORDERED_QUANTITY));
        links.add(new Link(SUPPLIER_CONFIRMATION, claim, SUPPLIER_DELIVERY_CLAIM));
        var receipts = sources.receipts(lines);
        new TreeSet<>(receipts.values()).forEach(id -> links.add(new Link(GOODS_RECEIPT_NOTE, id, RECEIPT_CONTEXT)));
        new TreeSet<>(lines).forEach(id -> links.add(new Link(GOODS_RECEIPT_LINE, id, WAREHOUSE_RECEIPT)));
        return links;
    }

    public void append(long incident, DeliverySources sources) {
        for (var link : links(sources, sources.claim(), sources.contributors())) {
            Long id = references.append(new EvidenceReference(incident, link.type(), Long.toString(link.id()),
                    link.role(), link.type().name() + " " + link.id(), sources.simulated(), EvidenceValidityState.VALID));
            if (id == null || id <= 0) throw new IllegalStateException("Missing evidence identity");
        }
    }

    /** Historical contributors may differ from today's eligible set. Never replace them on replay. */
    public void verify(long incident, DeliverySources sources) {
        var observed = new HashSet<Link>();
        var lines = new HashSet<Long>();
        long claim = 0;
        for (int page = 0; ; page++) {
            var rows = references.findByIncidentId(incident, page, 100);
            for (var row : rows) {
                long id = Long.parseLong(EvidenceReference.canonical(row.sourceRecordId()));
                if (row.simulated() != sources.simulated() || row.validity() != EvidenceValidityState.VALID
                        || !observed.add(new Link(row.sourceType(), id, row.role()))) {
                    throw new IllegalStateException("Ambiguous incident evidence");
                }
                if (row.sourceType() == SUPPLIER_CONFIRMATION) claim = id;
                if (row.sourceType() == GOODS_RECEIPT_LINE) lines.add(id);
            }
            if (rows.size() < 100) break;
        }
        if (!observed.equals(Set.copyOf(links(sources, claim, lines)))) {
            throw new IllegalStateException("Inconsistent evidence scope");
        }
    }
}
