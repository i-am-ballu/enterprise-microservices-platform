# Phase 7.16 — Secure incident and investigation read APIs

Development technical acceptance passed on 1 January 2027 for the applicable
checks. Seven manual checks remain deferred. Remote publication and formal
closure require separate verification.

## Scope and security

The [read API](incident-read-api.md) provides a paginated list, detail, evidence,
current discrepancy, impact, investigation and audit timeline. The authenticated
Procurement Executive must be active in the transaction snapshot and must have
created the business case. Creator filtering precedes pagination. Detection time
and incident ID descending give deterministic ordering within a snapshot. Separate
requests can observe different snapshots.

Missing and foreign IDs share the same 404 response for an authorized reader.
The default-deny policy remains in effect outside explicit routes. Detail and
child reads validate supported scope, creation audit and historical evidence.
DTOs use string identifiers and exact decimal strings. Audit actor IDs, raw
details and free-form source labels stay private.

These reads reuse the existing assessment and investigation services. They do
not close incidents or grant authority to write. A 300-unit delivery gap is
distinct from the conditional 200-unit shortage in the demonstration. Missing
inbound completeness and allocation evidence preserve operational uncertainty.
The UI must display conditional results with their assumptions.

## Verification

| Automated coverage | Passed |
|---|---:|
| Database-independent standard | 744 |
| Database-backed standard | 437 |
| Separate integrity diagnostics | 5 |
| Historical physical cases | 30 |
| Unique cumulative cases | 1,216 |

The standard suite passed 1,181 cases in 93 classes. With diagnostics, 1,186
fresh cases passed with no failures, errors or skips. The eight incident API
integration cases passed in both Asia/Kolkata and UTC and count once through
the standard suite. Security tests used signed test tokens. Guarded MySQL tests
used fixture principals and rollback transactions to exercise ownership, paging,
foreign and absent IDs, redaction, updated receipts and conditional impact.

## Development deployment

Application-only replacement used loopback binding, Hibernate validation,
disabled SQL initialization and Flyway disabled for this startup. JPA and
application startup succeeded. Health returned 200 UP. Anonymous identity
and incident-list requests returned 401.

Deployment evidence confirmed 14 successful migrations through V14, none
pending, 20 tables, 32 valid foreign keys, 100 enforced CHECK constraints and
zero orphans. Schema snapshots, business-data fingerprints and permission
checks matched across checkpoints. Candidate, rollback and fresh backup
checksums verified. Physical backup restoration remains untested.

## Manual Postman record

The operator reported 30 passes, zero failures and seven deferred cases.
This inventory is separate from automated coverage.

| Cases | Outcome | Scope |
|---|---|---|
| HEALTH-01–02 and AUTH-01–12 | 14 passed | Health, authentication, identity and denial controls |
| INC-01–10 | 10 passed | Authorized empty list, pagination, validation and access controls |
| INC-11–16 | 6 passed | Missing-resource rejection on six routes |
| INC-17–22 | 6 deferred | No owned incident for detail, evidence, discrepancy, impact, investigation or audit |
| INC-23 | 1 deferred | No genuine foreign incident for cross-creator denial |

An empty authorized list is valid. Missing-resource checks cannot establish
cross-creator denial. The automated fixture coverage does not turn deferred
manual cases into passes. Revisit the [Postman collection](../postman/incident-reads.postman_collection.json)
when authorized fixtures exist. No development fixtures were introduced for
acceptance. Angular presentation, write APIs and production deployment remain
outside this milestone.
