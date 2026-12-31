# Phase 7.14 — Business impact and production shortage acceptance

Development verification passed. Publication and milestone closure require separate review.

## Decision and ownership

Incident Management orchestrates a synchronous internal assessment for one open,
line-specific partial-delivery incident on a single-incident open case. Audit and
Evidence Management corroborate creation and historical links. Procurement interprets
order, supplier, invoice, warehouse, stock and demand records. Current detection uses
the existing receipt assessment across the order before selecting the incident line.
Business Impact Analysis owns the calculation and returns immutable results with
source identities, reasons and explicit assumptions. See the [design](business-impact-analysis.md).

The authenticated actor must be the original case creator and an active Procurement
Executive in the transaction snapshot. An incompatible transaction fails closed.
The read-only Spring transaction uses repeatable read, checks actual transaction
activity, physical isolation and disabled autocommit, and joins compatible work.
Ordinary reads share the snapshot. A later membership revocation need not appear
inside it. Future actions require fresh authorization and evidence validation.

The assessment has no write path. It preserves the incident, case, priority, evidence,
audit and financial records. The evaluation instant limits current observations.
Source references cannot reconstruct an arbitrary historical state.

## Quantities and uncertainty

For compatible product, line and unit scopes, available supply is independently
usable stock plus distinct additional usable arrivals after that observation and
through the production deadline. Potential shortage is max(0, demand − available
supply). BigDecimal arithmetic preserves precision and compares values numerically
across scales. An inclusive inventory balance already reflects earlier receipts.
GRNs, claims and invoice quantities cannot be added to it or substitute for it.

In the simulation, 1,000 ordered and claimed against 700 eligible receipts leaves a
**300-unit delivery discrepancy**. The invoice for 1,000 is financial evidence.
Given an independent balance of 700, unchanged usability, zero additional eligible
inbound and no competing allocation, demand of 900 gives a **conditional 200-unit
shortage**. Neither the discrepancy nor the invoice establishes production shortage.

V14 cannot establish inbound completeness, allocation or operational freshness.
Missing supply remains unknown even when no commitment exists. Explicit zero stock
differs from absent stock. The operational assessment returns `UNKNOWN` or, where
conflicts take precedence, `REVIEW_REQUIRED`, retaining known quantities and reasons.
Only the separate simulation may report `SHORTAGE_IDENTIFIED` or `NO_SHORTAGE`.
Its 24-hour freshness limit applies only to simulation. Ties, unresolved receipts,
competing demand and ambiguous timing can prevent an illustration.

A further eligible 300 clears the current quantity gap without rewriting the
incident. The earlier balance cannot establish updated coverage. A subsequent
independent balance of 1,000 supports zero conditional shortage under the same
assumptions. Operational uncertainty remains.

## Verification

| Unique automated coverage | Passed |
|---|---:|
| Database-independent standard | 700 |
| Database-backed standard | 421 |
| Incident FK and GRN diagnostics | 5 |
| Historical physical acceptance | 30 |
| Total | 1,156 |

The 88 standard classes passed 1,121 invocations. With diagnostics, 1,126 fresh
cases passed with zero failures, errors or skips. The eight impact integration
cases passed in both Asia/Kolkata and UTC and are already in the standard count.
Historical physical cases were carried forward. No new locking writer was introduced.

Guarded tests exercised shared and independent snapshot visibility, incompatible
isolation, creator restrictions, missing incidents, product isolation, competing
demand and receipt completion. Fixture writes ran in rollback transactions.
Assertions checked incident state, evidence and audit invariants. Final fixture
cleanup alone cannot establish absence of transient writes.

## Development deployment and manual checks

The application-only replacement disabled Flyway and SQL initialization for startup,
used Hibernate validation and bound to loopback. The deployment verified 14 successful
migrations with none pending, 20 tables, 32 foreign keys, 100 enforced CHECK constraints
and zero orphans. Metadata, migration history, business-data fingerprints, IAM and
runtime permissions matched before and after. Checks included 19 source reads,
12 locking-read probes and four INSERT permission metadata checks. Startup, JPA,
health and anonymous identity rejection passed. The fresh V14 backup and rollback
executable passed integrity checks. Physical backup restoration remains untested.

The operator attested to all 14 Postman requests and required response assertions.
Two health checks returned 200. Procurement, warehouse and finance each passed login
and identity checks (200) and forbidden access (403). Anonymous access, incorrect
password and invalid token each returned 401. These manual checks are separate from
automated coverage and exercise existing HTTP security, not an impact endpoint.

No public impact API, UI, persisted impact history, automatic resolution, priority
change, payment decision or production deployment is included.
