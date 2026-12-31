# Phase 7.11 acceptance — GRN validity, evidence conflict assessment and received quantity aggregation

Development acceptance completed on 31 December 2026. Publication is a separate owner decision. The baseline is [Phase 7.10](phase-7-10-acceptance.md), commit `faf437d`. The database remains at V14.

## Accepted scope

[Procurement](system-architecture.md#phase-711-grn-assessment) now evaluates all persisted GRNs and review history for a purchase order before projecting a requested line. The [assessment contract](grn-validity-and-aggregation.md) keeps ordered quantities, confirmed subtotals and authoritative quantities distinct. Exact decimal sums preserve over-receipts and separate line units. Neither a supplier claim nor an invoice establishes physical receipt.

Both document and line status must permit counting. A duplicate cannot add quantity. A supported effective replacement supersedes the complete original. A rejected correction leaves an otherwise valid original intact. Review revisions must be contiguous and consistent, with [audit corroboration](audit-management.md#phase-711-receipt-review-corroboration). No fallback to an older affirmative decision is allowed. A conflict takes precedence over missing evidence while retaining both reasons. Material uncertainty withholds authoritative results. Missing evidence cannot establish physical receipt of zero.

## Verification inventory

| Unique automated coverage | Passed |
|---|---:|
| Database-independent | 577 |
| Database-backed standard | 397 |
| **Standard regression across 78 classes** | **974** |
| Incident FK diagnostics | 3 |
| GRN zero-reference diagnostics | 2 |
| **Fresh regression and diagnostics** | **979** |
| [Historical V11 physical rehearsal](phase-7-7-acceptance.md) | 11 |
| [Historical V12 physical rehearsal](phase-7-8-acceptance.md) | 1 |
| [Historical V14 physical acceptance](phase-7-10-acceptance.md) | 9 |
| **Consolidated unique automated cases** | **1,000** |

The standard suite includes 85 new cases across 62 evaluator tests, 15 service tests and 8 integration tests. The same eight integration cases passed under Asia/Kolkata and UTC. Neither timezone reruns nor earlier attempts increase the inventory. The completed recovery reported no failures, errors or skips across all five commands.

### Failure and recovery history

1. The initial Kolkata execution ran eight cases. Seven passed. The independent read correctly could not see an uncommitted order. Spring translated the repository's `IllegalArgumentException` into `InvalidDataAccessApiUsageException` with the message `Unknown order`. The assertion required the original application exception. The launcher incorrectly displayed zero invocations for the failed class. Surefire preserved the actual eight.
2. The reader now returns an empty optional when the order is absent. The service raises the application exception outside the translation boundary. Four offline tests cover absent and present orders and persistence error propagation. The original integration assertion and isolation checks remain intact. The launcher now records counts separately from success.
3. All five Maven commands passed in the next recovery. The operator interrupted final maintenance verification before the last idle record was sealed. This run was incomplete and contributed no additional cases.
4. The final recovery passed both timezone runs, standard regression and both diagnostics with complete postflight evidence. Restricted runtime reads succeeded. Test schema and history stayed at V14. All 32 FK checks passed, only three seeded roles remained in application tables, and final test clients, transactions and lock waits were zero.

The integration cases exercised a compatible owner transaction, visibility of review and audit inserts, independent transaction isolation, and rejection of a weaker outer isolation level. No new physical contention rehearsal was performed.

## Application-only development deployment

Both executable archives passed integrity checks. Both contained the 14 reviewed migration files and two application configurations byte-for-byte. The candidate retained all existing application classes and 91 runtime libraries and added 21 compiled classes. The previous application JAR was preserved separately for controlled rollback.

Before replacement the operator verified the live development history against all packaged migrations, with zero pending. A fresh private V14 backup passed structure, row-count, fingerprint and SHA-256 checks. After graceful application shutdown the authoritative exclusive snapshot matched the backup baseline. The candidate started once on loopback with Flyway disabled for this startup only, Hibernate validation enabled and SQL initialization disabled. Repository defaults remained unchanged. JPA initialization, application health, listener ownership and unauthenticated current-user rejection passed. The MySQL process and signing-key metadata were preserved.

| Development postflight | Accepted result |
|---|---:|
| Successful migrations / pending | 14 / 0 |
| V14 Flyway checksum | -1260514716 |
| Tables including Flyway history | 20 |
| Foreign keys / orphan relationships | 32 / 0 |
| Enforced CHECK constraints | 100 |

Five snapshot records matched, including history, schema metadata, IAM and table counts. Backup, live preflight, confirmed, maintenance and postflight fingerprints agreed across all 20 tables. The backup and rollback JAR were verified without restoring the backup or running a rollback. No production deployment took place.

## Operator-attested Postman checks

The operator confirmed the actual statuses and required response assertions for all 14 requests. No individual execution times were supplied. These are separate from automated coverage and from the launcher's health and unauthorized-access checks.

| Cases | Request sequence | Actual HTTP |
|---|---|---|
| HEALTH-01 and HEALTH-02 | GET /actuator/health before and after, both UP | 200, 200 |
| AUTH-01–03 | Procurement Executive login, identity and role, default deny | 200, 200, 403 |
| AUTH-04–06 | Warehouse Manager login, identity and role, default deny | 200, 200, 403 |
| AUTH-07–09 | Authorized Finance User login, identity and role, default deny | 200, 200, 403 |
| AUTH-10–12 | Missing authentication, incorrect password, invalid bearer | 401, 401, 401 |

Login used POST /api/auth/login. Identity used GET /api/auth/me. Default deny used GET /api/other. The 12 IAM checks and two health checks did not exercise a public receipt assessment route.

## Remaining boundaries

- The calculation is internal and read-only. No public API, Angular workflow, new role, AI investigation, incident transition or financial action was introduced.
- The result describes a transaction snapshot. It cannot establish external completeness, prove simulation provenance or reconstruct past role membership. A later writer must authorize and revalidate before acting.
- Unsupported graphs and material ambiguity remain held. Durable conflict handling, trusted ingestion, operational evidence association and large-history performance verification remain deferred.
- The prior Flyway compatibility and initialization warnings remain relevant to future upgrades. Disabling Flyway for this launch did not validate a new Flyway version or change future startup defaults.
