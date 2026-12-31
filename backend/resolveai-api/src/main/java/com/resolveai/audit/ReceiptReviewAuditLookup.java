package com.resolveai.audit;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Verify review attribution without exposing audit payloads or an audit repository. */
@Component
public class ReceiptReviewAuditLookup {
    private final NamedParameterJdbcTemplate jdbc;

    public ReceiptReviewAuditLookup(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Attribution(long review, long receipt, long actor) {
        String reference() {
            return "WAREHOUSE_RECEIPT_REVIEW:" + review;
        }
    }

    public Set<Attribution> corroborated(List<Attribution> expected) {
        Set<Attribution> matches = new HashSet<>();
        for (int i = 0; i < expected.size(); i += 256) {
            var batch = expected.subList(i, Math.min(expected.size(), i + 256));
            var byRef = new java.util.HashMap<String, Attribution>();
            batch.forEach(a -> byRef.put(a.reference(), a));
            jdbc.query("""
                    SELECT source_reference, MIN(entity_id), MIN(actor_user_id), MIN(actor_type)
                    FROM audit_event
                    WHERE action_type='RECEIPT_CONFLICT_REVIEWED' AND entity_type='GOODS_RECEIPT_NOTE'
                      AND outcome='SUCCESS' AND source_reference IN (:refs)
                    GROUP BY source_reference HAVING COUNT(*)=1
                    """, Map.of("refs", byRef.keySet()), row -> {
                var a = byRef.get(row.getString(1));
                if (a != null && a.receipt() == row.getLong(2) && a.actor() == row.getLong(3)
                        && "USER".equals(row.getString(4))) {
                    matches.add(a);
                }
            });
        }
        return Set.copyOf(matches);
    }
}
