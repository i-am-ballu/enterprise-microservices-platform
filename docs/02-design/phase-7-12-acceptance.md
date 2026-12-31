# Phase 7.12 acceptance — deterministic procurement discrepancy detection

## Implemented scope

Incident Management evaluates a purchase order or selected line synchronously through a narrow Procurement read interface. Procurement reuses the Phase 7.11 receipt assessment, including audit corroboration, and evaluates supplier statements. The detector returns immutable results with independent quantity, claim and commitment dimensions. See the [design and demonstration scenarios](procurement-discrepancy-detection.md).

The detector starts or joins a repeatable-read transaction. The adapter requires transaction participation and receipt assessment checks physical isolation and autocommit. The whole order is assessed before line projection. An incompatible transaction is rejected. Read results describe the current snapshot. Future state-changing callers must authorize and revalidate before acting.

- Compare exact decimal quantities within each PO line, product and unit. Keep excess and outstanding quantities separate. Missing authoritative receipts withhold both differences. Eligible zero is distinct from missing evidence.
- Check explicit supplier correction links, consistent context and increasing revisions. Revision gaps are allowed. Competing or broken histories prevent effective selection. Ambiguous supplier statements leave independently established receipt facts available.
- A full delivery claim against 700 eligible units on a simulated 1,000-unit line yields a 300-unit gap and a partial-delivery finding. A further independent 300 units closes the gap without changing incident state. Both directions of claim mismatch are retained.
- A promise on a claim does not create a commitment. Compare effective commitments with a UTC millisecond clock. Potential delay requires an elapsed promise, outstanding order quantity and receipts below the promised amount.

## Automated acceptance

| Unique coverage | Passed |
|---|---:|
| Database-independent standard | 616 |
| Database-backed standard | 407 |
| Standard subtotal across 81 classes | 1,023 |
| Separate incident FK and GRN diagnostics | 3 + 2 |
| Fresh subtotal | 1,028 |
| Previously accepted V11, V12 and V14 physical cases | 11 + 1 + 9 |
| Consolidated unique automated cases | 1,049 |

The 49 additions comprise 39 offline and 10 guarded MySQL cases. All recorded suites passed without failures, errors or skips. The ten targeted cases passed in both Asia/Kolkata and UTC with test JVM timezones verified. Both targeted runs repeat standard coverage and add no unique cases.

Guarded tests exercised the simulated two-receipt scenario, unchanged operational record counts, corrected and ambiguous supplier history, simulation mismatch, UTC commitments, missing versus excluded receipts, whole-order uncertainty, duplicate and pending corrected receipts, weaker isolation rejection and independent transaction visibility. The isolated database retained the three permanent roles and no transactional fixtures. All 32 FK checks passed.

## Development deployment

The application-only replacement used the verified offline executable. Both candidate and rollback packages contained all fourteen migrations, both application configurations and the same 91 runtime libraries. A fresh V14 backup passed structural, row-count, fingerprint and checksum verification. The prior executable was preserved. No physical restore or rollback was exercised.

Before startup, deployment checks verified runtime read access, existing migration history and zero pending migrations. Startup used process-only overrides disabling Flyway and SQL initialization, enabling Hibernate schema validation and binding to loopback. JPA and application startup succeeded. Deployment evidence records HTTP 200 UP and anonymous current-user rejection with HTTP 401.

The sealed snapshots showed unchanged V14 history, schema metadata and counts across 20 tables, 14 successful migrations, 32 foreign keys, 100 enforced CHECK constraints and zero orphans. V14 retained checksum -1260514716. The backup, maintenance and postflight row fingerprints matched. These are deployment-time observations.

## Operator-attested Postman acceptance

The operator confirmed all required response assertions and expected statuses against the deployed development application. Each role sequence used POST /api/auth/login, GET /api/auth/me and authenticated GET /api/other. Identity checks covered active user and assigned role.

| Cases | Scope | Operator-confirmed HTTP |
|---|---|---|
| HEALTH-01 and HEALTH-02 | Public health before and after, UP | 200, 200 |
| AUTH-01–03 | Procurement Executive | 200, 200, 403 |
| AUTH-04–06 | Warehouse Manager | 200, 200, 403 |
| AUTH-07–09 | Authorized Finance User | 200, 200, 403 |
| AUTH-10–12 | Anonymous identity request, incorrect login, invalid bearer | 401, 401, 401 |

The 12 IAM and two health checks are separate from automated coverage. The record transcribes operator attestation without independent replay, response captures or individual execution times.

## Limits

No public detector endpoint, Angular workflow, migration, new dependency or production deployment was introduced. Manual HTTP checks exercise application security and availability only. Detection creates no incident, case, audit or evidence records and cannot resolve incidents or authorize financial actions. AI investigation and impact calculation remain deferred.

Complete histories are materialized in memory. Simulation flags alone cannot authenticate provenance. Independent statements may lack shipment identity. Date-only warehouse records cannot prove contractual lateness. A discrepancy does not establish supplier fault, historical state or physical non-delivery.
