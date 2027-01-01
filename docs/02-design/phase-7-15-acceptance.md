# Phase 7.15 — Evidence-based incident investigation

Development technical acceptance passed on 1 January 2027. Remote publication
and formal milestone closure require separate verification.

## Accepted behavior

[Incident investigation](incident-investigation.md) explains one authorized
[impact assessment](business-impact-analysis.md). Incident Management validates
the initiating case creator's active Procurement Executive authority, incident
scope, creation audit and evidence links through the existing assessment service.
The internal operation uses one read-only repeatable-read transaction. It rejects
incompatible isolation. Membership is evaluated in the snapshot. Later revocation
may require a fresh read and any subsequent action must revalidate authority.

The immutable findings distinguish recorded facts, discrepancies, conflicts,
missing information, conditional assumptions and manual review needs. Typed
references identify supporting records. They do not preserve historical copies
of every source value. Explanations use deterministic codes and exact quantities
from the assessment without duplicating procurement calculations.

In the demonstration, 1,000 ordered and claimed against 700 eligible receipts
leaves a 300-unit delivery gap. Neither the claim nor the invoice proves physical
delivery or supplier fault. With demand of 900 and independent usable stock of
700, a shortage of 200 is conditional on unchanged stock usability, zero other
usable inbound and no competing allocation. The 24-hour freshness limit applies
only to simulation. Incomplete inbound and allocation evidence leaves operational
coverage unknown. Conflicts can require review.

An additional eligible 300 clears the current gap while the original open incident
and evidence links survive. A later independent stock observation is needed to
reassess coverage. Investigation does not resolve incidents, alter priorities,
write evidence or audit events, or authorize payments.

## Automated acceptance

| Coverage | Passed |
|---|---:|
| Database-independent standard | 715 |
| Database-backed standard | 429 |
| Separate incident FK and GRN diagnostics | 5 |
| Previously accepted physical cases | 30 |
| Unique cumulative cases | 1,179 |

The standard run passed 1,144 invocations across 90 classes. With diagnostics,
1,149 fresh cases passed with zero failures, errors or skips. The 15 new unit
cases and eight new integration cases are included. Targeted runs passed all
eight cases in both Asia/Kolkata and UTC and add no unique cases.

Guarded integration exercised shared fixture visibility, creator and anonymous
access restrictions, incompatible isolation, missing incidents, conflicting and
stale inventory, and receipt completion. The tests use transactional fixture writes
with rollback. Incident state, original references and audit count assertions
supplemented the independent fixture cleanup checks. No new physical writer
rehearsal was needed.

## Development and manual acceptance

The application-only replacement disabled Flyway and SQL initialization for this
startup and used Hibernate validation. JPA initialization, loopback listener
ownership, HTTP 200 UP and anonymous identity rejection passed. Deployment evidence
confirmed unchanged V14 history with 14 successful migrations and none pending,
20 tables, 32 valid foreign keys, 100 enforced CHECK constraints and zero orphans.
Database snapshots, business-data fingerprints and runtime permission records
matched across their respective checkpoints. The candidate, rollback executable
and fresh database backup passed checksum verification. Physical backup restoration
remains untested.

The operator attested to 14 successful Postman requests and all required assertions.
Two health checks returned 200. Procurement, warehouse and finance each passed
login and identity checks (200) and forbidden access (403). Anonymous access,
incorrect password and invalid token returned 401. These checks exercise existing
HTTP security and health and are separate from automated coverage.

Investigation remains internal. Public routes, Angular presentation, external AI,
persistent investigation history, action execution and production deployment are
outside this acceptance.
