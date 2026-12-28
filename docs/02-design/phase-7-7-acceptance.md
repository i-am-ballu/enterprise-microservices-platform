# Phase 7.7 acceptance — Incident Management persistence

Development and isolated MySQL verification passed on 26.7.0 through V11. This milestone covers persistence and referential integrity. Operational detection, assignment, resolution, invoice approval, and audit-backed workflows remain outside the release. See the [architecture](system-architecture.md), [ER contract](database-er-diagram.md) and [FK investigation](incident-order-fk-investigation.md).

## Unique automated inventory

| Suite | Passed |
|---|---:|
| Database-independent standard tests | 301/301 |
| Database-backed standard tests | 209/209 |
| Incident FK diagnostic | 3/3 |
| GRN zero-reference diagnostic | 2/2 |
| Disposable V11 rehearsal | 11/11 |
| **Total** | **526/526** |

The standard suite passed 510/510. The disposable total includes eight observed concurrency races. Targeted repeats passed 2/2 original incident cases, 2/2 procurement parent updates and 54/54 incident integration cases in each of Asia/Kolkata and UTC. These repeats and manual smoke tests are excluded from the unique total.

The final isolated gate returned `SCHEMA_OK` with V1–V11 successful, 17 tables, three permanent roles, zero transactional records and no orphans. Rollback tests used the dedicated test profile, database guard and ephemeral JWT configuration. The separate disposable harness intentionally committed fixtures and requires a fresh environment for each run.

## Development acceptance

The operator created and checksum-verified a private backup before migrating from V9 through V10 and V11. The recorded V1–V9 history, existing FK and CHECK snapshots and deterministic business-data fingerprints matched before and after deployment. The 11 migration files matched the deployment SHA-256 manifest, packaged application and recorded Flyway checksums.

Development verification reported 17 tables, 25 foreign keys, 69 enforced checks and no orphan relationships. Three active demo accounts, three business roles and three assignments were preserved. No unexpected cases or incidents appeared. Spring Boot started, Hibernate validation passed and actuator health returned HTTP 200 UP. All eight manual Postman checks passed across the three demo identities and negative authentication scenarios.

## Compatibility follow-up

Flyway 12.11.0 warned that MySQL 26.7 is newer than its latest verified MySQL version, 9.4. Acceptance is specific to the tested stack. Before a database or driver upgrade, revalidate the exact FK errors, parent protection, index shape, UTC timestamps and concurrent behavior. A future server may reject the original V10 probe. Investigate that result before revising the historical reproduction requirement.

Flyway also warned that `initSql` is deprecated and recommends an `afterConnect` callback. Plan a separately reviewed transition before removal. Preserve UTC on migration and runtime connections, update the test guard in lockstep and rerun both timezone suites. No settings changed for this release.

Keep the backup, raw logs, credentials, server identifiers and connection reports outside Git. The aggregate results here and in the investigation are the sanitized record. Disposable retirement requires explicit authorization and a fresh socket, UUID, port and data-directory check.
