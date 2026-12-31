# Phase 7.14 — Business impact and production shortage

## Decision boundary

Incident Management calls `IncidentImpactService.assess(incidentId)` internally. There is no
request body, new role, external route, UI or persistent assessment. A trusted authenticated
Procurement Executive must have an active assignment in the snapshot and be the original
case creator. The service accepts one open line-specific partial-delivery incident on a
single-member open case. Missing or ambiguous identity, unsupported recurrence, broken
creation audit and invalid historical evidence fail closed. No new authorization grant is
inferred from ownership. This read cannot authorize later writes.

The service checks the [original creation](audited-delivery-incident-creation.md) through
Audit and Evidence Management. Procurement validates the historical claim and contributors
independently of the current eligible set. The current [discrepancy](procurement-discrepancy-detection.md)
reuses complete-order receipt assessment before line projection. The result retains the
incident, case, evidence IDs, GRN documents, reviews, supplier histories, contributors,
current PO position and typed impact observations. Source IDs link back to observations.
They do not constitute an immutable historical snapshot.

## Knowledge and scope

Use one Spring REQUIRED read-only repeatable-read transaction. A participating owner must
already provide repeatable read with autocommit off. The service uses ordinary reads only,
including IAM membership, and never opens a second transaction. The evaluation instant
comes from detection's UTC clock at millisecond precision. It is a cutoff for a current
snapshot. Neither date-only GRNs nor recording times establish physical delivery times.
There is no arbitrary historical as-of input.

Procurement selects the latest inclusive product balance with both effective and recorded
times at or before evaluation in the same simulation context. Keep all ties. Equal values
with different scales agree numerically, but even equal ties withhold the simulation.
Compare exact units, with no silent conversion. A stock observation must strictly follow
the latest relevant receipt recording to support a simulation. Same-millisecond ordering
is ambiguous. A later receipt does not update stock. Explicit zero stock remains a known
observation. Absent stock remains unknown.

Requirements inherit their PO-line unit. Preserve each recorded observation. Repeated
requirements on the target line require review. Other demand on the same product due by
the target deadline competes for that balance, including demand on other orders.
No allocation or revision order is inferred. A passed deadline cannot be reconstructed.
Invoice lines represent payment requests only. Keep each identified line and expose a
single quantity only when unambiguous. Never add invoices, claims, commitments or GRNs
to inclusive stock.

## Calculation and uncertainty

Business Impact Analysis owns exact decimal arithmetic. Available supply equals usable
stock plus distinct, additional usable supply after the stock observation and through
the inclusive production deadline. Potential shortage is the positive part of demand
minus available supply. Duplicate or already reflected inbound cannot enter the calculation.

V14 cannot prove completeness of other usable inbound, even when there are no commitments.
It also lacks a trusted allocation guarantee and an operational stock freshness policy.
Consequently the authoritative status is UNKNOWN, or REVIEW_REQUIRED when a conflict
takes precedence. The reasons retain missing information alongside conflicts.
There is no operational shortage quantity or caller-provided completeness switch.

A separately labelled simulation can yield SHORTAGE_IDENTIFIED or NO_SHORTAGE. Its
explicit assumptions are unchanged usable stock, zero additional eligible inbound by the
deadline and no competing allocation. A conservative 24-hour maximum observation age
applies only to this illustration. It is not an approved operational freshness SLA.
No conflicting evidence, missing demand, unresolved receipts or stale balance may
support the illustration. The package-private arithmetic can model explicitly scoped
hypothetical arrivals. The application has no trusted inbound feed.

| Simulated state | PO shortfall | Conditional production shortage |
|---|---:|---:|
| 1,000 ordered, claimed and invoiced, 700 eligible received, 700 independently usable, 900 required | 300 | 200 |
| Additional 300 received, no later stock observation | 0 | Unknown |
| Additional 300 received, subsequent independent balance of 1,000 | 0 | 0 |

The operational result remains uncertain in all three rows. No historical incident,
case, priority, audit, evidence, inventory, invoice or payment state changes. No migration
or physical writer rehearsal is needed. The conceptual impact history table is deferred.

## Verification

Exercise the calculation offline. Run guarded rollback-only IncidentImpactIntegrationTest
in both timezones only after isolated database approval. Check real transaction sharing,
isolation rejection, evidence continuity, unchanged audit and incident state, and
post-test cleanup. Preserve the existing standard and separate diagnostic inventories.
