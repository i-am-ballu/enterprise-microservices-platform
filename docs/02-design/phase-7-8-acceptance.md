# Phase 7.8 acceptance — Audit Management persistence

Development and isolated MySQL 26.7.0 verification passed through V12. This record summarizes operator-verified deployment and test results. See the [architecture](system-architecture.md#phase-78-mandatory-recording), [ER contract](database-er-diagram.md#phase-78-audit-persistence) and [audit recording contract](audit-management.md).

## Unique automated inventory

| Suite | Passed |
|---|---:|
| Database-independent standard tests | 351/351 |
| Database-backed standard tests | 257/257 |
| Incident FK diagnostic | 3/3 |
| GRN zero-reference diagnostic | 2/2 |
| Disposable V12 physical transaction rehearsal | 1/1 |
| **Currently executable inventory** | **614/614** |
| Historical disposable V11 rehearsal | 11/11 |
| **Unique total across milestones** | **625/625** |

The standard suite passed 608/608. The five diagnostics and V12 rehearsal ran separately. The [V11 results](phase-7-7-acceptance.md) are historical and were not rerun. Both disposable environments are retired. Repeating the V12 proof requires a fresh, separately authorized instance. Timezone repeats and manual checks do not increase the automated total.

## Schema and isolated verification

Both databases recorded 12 successful migrations, 18 tables including Flyway history, 27 foreign keys, 80 enforced CHECK constraints and zero invalid FK relationships. [V12](../../backend/resolveai-api/src/main/resources/db/migration/V12__create_audit_event_table.sql) has Flyway checksum `451628810` and SHA-256 `b67b1a2e9792a7f0c43ef44132e92c2d2a14637cc81493df010c836680082a2b`.

The 12-column `audit_event` table has one generated primary key, four secondary indexes, two optional references with RESTRICT on update and delete, and 11 enforced checks. USER requires an existing actor and SYSTEM requires a null actor. The case link is optional. Entity type and positive ID identify a logical target. A shared correlation UUID groups events without deduplicating them.

The guarded isolated suite passed 48/48 audit cases in each of UTC and Asia/Kolkata. Direct JDBC LocalDateTime mapping preserved database-generated UTC DATETIME(3) values through reload and comparison with raw MySQL values at millisecond precision. Three permanent roles and zero transactional fixtures remained after rollback.

## Physical transaction evidence

The Spring proxy requires a writable owner transaction for `AuditRecorder.recordMandatory`. The recorder joins it, appends a SUCCESS event and flushes. Only the owner commits. Validation or persistence failures must propagate.

On independent disposable MySQL, a late supplier constraint failure (3819, `chk_supplier_name`) after audit flush rolled back both business and audit records. A subsequent successful commit was visible through a fresh physical connection. Two IAM fixtures, one Business Case and one audit event survived, with no supplier rows or invalid references. Deleting the referenced actor and case failed separately with SQLSTATE 23000 and error 1451 on `fk_audit_event_actor` and `fk_audit_event_case` respectively. Sanitized evidence was preserved and checksum-verified outside Git. The disposable server was shut down and its private directory removed.

## Development acceptance

The private V11 backup contained all 17 previous tables. Structure, backup SHA-256, preflight and postflight evidence checksums and executable JAR checksum passed verification. All 12 packaged migrations matched source bytes. MySQL stayed running during application replacement. Flyway applied V12, Hibernate initialized and actuator health returned HTTP 200 UP.

Database identity, V1–V11 history, IAM assignments, existing indexes, foreign keys, checks, keys and per-table counts matched before and after deployment. Original, pre-start, post-migration and final business fingerprints matched, preserving procurement and incident data. Three active development users, three roles and three assignments remained. The audit table was empty at acceptance.

All 12 manual security checks passed. Procurement, Warehouse and Finance each passed login, current identity and role verification, and default-deny authorization. Unauthenticated requests, incorrect passwords and invalid bearer tokens were rejected.

## Limits and compatibility follow-up

There is no public audit REST API, Angular timeline or independent DENIED/FAILURE recorder. Owning modules must validate logical target existence, authority, case scope and trustworthy simulation provenance because events have no simulation flag. The append-oriented Java contract cannot prevent privileged SQL changes. Database-level tamper protection and cryptographic tamper evidence remain outside scope.

Retain the [Phase 7.7 compatibility follow-up](phase-7-7-acceptance.md#compatibility-follow-up) for Flyway's MySQL version warning and deprecated initialization SQL. Recheck FK enforcement and both timezone suites before changing that stack. Keep credentials, backups and private logs outside Git.
