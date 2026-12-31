package com.resolveai.procurement.assessment;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** A scoped projection issued only by Procurement after persisted relationship checks. */
public final class DeliverySources {
    private final long order;
    private final long line;
    private final long claim;
    private final boolean simulated;
    private final Map<Long, Long> membership;
    private final Set<Long> contributors;
    private final Set<Long> claims;

    DeliverySources(long order, long line, long claim, boolean simulated, Map<Long, Long> membership,
                    Set<Long> contributors, Set<Long> claims) {
        if (order <= 0 || line <= 0 || claim <= 0 || !claims.contains(claim) || contributors.isEmpty()
                || !membership.keySet().containsAll(contributors)
                || membership.entrySet().stream().anyMatch(e -> e.getKey() <= 0 || e.getValue() <= 0)) {
            throw new IllegalStateException("Incomplete delivery sources");
        }
        this.order = order;
        this.line = line;
        this.claim = claim;
        this.simulated = simulated;
        this.membership = Map.copyOf(membership);
        this.contributors = Set.copyOf(contributors);
        this.claims = Set.copyOf(claims);
    }

    public long order() { return order; }
    public long line() { return line; }
    public long claim() { return claim; }
    public boolean simulated() { return simulated; }
    public boolean containsClaim(long id) { return claims.contains(id); }
    public Set<Long> contributors() { return contributors; }

    public Map<Long, Long> receipts(Set<Long> lines) {
        var result = new TreeMap<Long, Long>();
        for (long id : lines) {
            var document = membership.get(id);
            if (document == null) throw new IllegalStateException("Receipt outside incident scope");
            result.put(id, document);
        }
        return Map.copyOf(result);
    }
}
