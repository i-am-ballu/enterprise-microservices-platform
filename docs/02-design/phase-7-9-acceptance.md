# Phase 7.9 acceptance — Evidence Management persistence

Development and isolated MySQL 26.7.0 verification passed through V13. This record summarizes operator-verified test and deployment results. See the [architecture](system-architecture.md#evidence-management), [ER contract](database-er-diagram.md#evidence-management) and [observation contract](evidence-management.md).

## Unique automated inventory

| Suite | Passed |
|---|---:|
| Database-independent standard tests | 415/415 |
| Database-backed standard tests | 325/325 |
| Incident FK diagnostic | 3/3 |
| GRN integrity diagnostic | 2/2 |
| **Distinct cases executed for Phase 7.9** | **745/745** |
| [Historical V12 physical transaction rehearsal](phase-7-8-acceptance.md) | 1/1 |
| [Historical V11 disposable rehearsal](phase-7-7-acceptance.md) | 11/11 |
| **Unique total across milestones** | **757/757** |

The standard suite passed 740/740. The five diagnostics ran separately. All executed tests had zero failures, errors and skips. The two Spring context cases and the 68 Evidence integration cases passed, with the latter verified in both Asia/Kolkata and UTC. Targeted repeats do not increase the total. Neither disposable rehearsal was rerun. Manual checks are counted separately.

## Schema and isolated verification

Both databases recorded 13 successful migrations, 19 tables including Flyway history, 28 foreign keys and 88 enforced CHECK constraints. [V13](../../backend/resolveai-api/src/main/resources/db/migration/V13__create_evidence_reference_table.sql) has Flyway checksum `-455750896` and SHA-256 `d41c781fc08b51a61c16656f749876690693a7d6f981bca205e8ebc011ff38a6`. V1–V12 retained their original bytes.

The nine required columns of `evidence_reference` preserve the incident link, typed source identity, role, validity, label, simulation indicator, generated ID and UTC persistence time. The table has two secondary indexes, eight checks and one mandatory FK to the incident. Both PO-wide and line-specific incidents were covered. Tests compared generated and reloaded DATETIME(3) values with raw MySQL timestamps under both JVM timezones.

On both insert and update, guarded JDBC tests rejected zero incident IDs with error 3819. Positive IDs verified absent from the parent table failed with error 1452. A referenced incident key update failed with error 1451. Metadata confirmed RESTRICT on both update and delete. Physical deletion of a referenced incident was not separately tested. The isolated database retained three permanent roles and zero temporary business records. Checks found no orphan evidence, invalid source IDs, zero GRN references or orphan incidents.

## SQL compatibility investigation

The first read-only probe failed with MySQL error 3995 (HY000). Binary values produced by `CHAR()` made the UNION candidate column binary, which was incompatible with `REGEXP_LIKE` and the utf8mb4 collation. The corrected probe used `CHAR(... USING utf8mb4)` and explicitly normalized the candidates to utf8mb4. All 19 cases matched expectations. Only the probe inputs changed. The migration retained its VARCHAR source column, character-based digit check and binary comparison for the 19-digit upper bound.

## Development acceptance

The operator backed up the complete 18-table V12 database and verified its structure and SHA-256. The private executable JAR, migration manifests and preflight and postflight evidence passed checksum verification. The archive stayed outside Git with directory mode 700 and file mode 600. Backup restoration was not rehearsed.

The previous application stopped gracefully while the original MySQL process stayed running. The private launcher was corrected to use direct `getpass` prompts, require an interactive terminal and reject insecure fallback. The launcher passed syntax verification. This operational change affected no application or migration files. The verified JAR started successfully, Flyway applied V13 and actuator health returned HTTP 200 UP.

All 28 physical foreign keys were checked independently with zero orphan relationships. Existing database identity, V1–V12 history, IAM assignments, indexes, foreign keys, CHECK constraints, keys, columns and counts were preserved. Deterministic business-data fingerprints matched at the initial backup, immediately before startup, after migration and at final verification. Procurement and incident counts were unchanged. Three active demo users, three roles and three assignments remained. Evidence and audit tables each contained zero rows. Existing JWT signing key file metadata was unchanged.

All 12 manual Postman checks passed. Procurement, Warehouse and Finance each passed login, current-user identity and default-deny checks. Unauthenticated requests, an incorrect password and an invalid bearer token were rejected.

## Limits and follow-up

The internal append operation requires an existing writable Spring transaction. Application immutability cannot prevent privileged SQL changes. References preserve observation metadata without freezing source payloads. Future services must establish source existence, revision, incident scope, authorization, actual meaning and trusted simulation provenance. The simulation flag alone cannot establish origin.

Evidence review, current validity selection, eligibility and automatic correlation remain deferred. Repeated observations confer no precedence. No evidence REST endpoints, AI investigation or finding associations were introduced. Keep private deployment helpers, credentials, raw logs, data and backups outside Git.
