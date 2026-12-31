# Phase 7.8 — Audit Management persistence

Accepted on development and isolated MySQL through V12 (Flyway checksum `451628810`). The [Phase 7.8 acceptance record](phase-7-8-acceptance.md) covers physical transaction verification, data preservation and all 12 manual security checks. See the [physical schema](database-er-diagram.md#phase-78-audit-persistence) and [transaction architecture](system-architecture.md#phase-78-mandatory-recording).

## Contract

Only the owner of an authorized operation calls the injected `AuditRecorder.recordMandatory(AuditEventCommand)`. Supply a persisted logical target and an application-generated UUID (use `AuditEventCommand.newCorrelationId()` at the workflow boundary). Reuse the UUID across related steps. It is stored in canonical text form. It groups events and provides no idempotency guarantee. The business owner must separately enforce command identity, retry safety and concurrency. Never take audit commands or actor IDs directly from HTTP.

- USER requires a positive user ID. SYSTEM requires a null user ID and a trusted system origin. A stored FK proves existence only. The owning service establishes current identity, permissions, case linkage and any human approval. AI has no approval authority.
- The case ID is optional. A supplied case for a Business Case action must match its target. `AuditAction` maps each stable action code to exactly one `AuditEntityType`. Codes are persisted by name. Do not rename them without a compatibility plan. The business owner verifies each logical subject and source against the correct module and validates their relationship to the case.
- Optional source is a typed reference rendered as `TYPE:positiveId` (maximum 255 ASCII characters). Details accept only a controlled reason rendered as `reason=CODE` (maximum 128 ASCII characters). Never introduce raw payloads, exception text, credentials, tokens, hashes, keys or arbitrary free text. Database checks alone cannot enforce the Java vocabulary.
- The twelve columns have no simulation indicator. Require durable, trustworthy provenance through the linked source and case. Do not initiate autonomous simulated activity if its context cannot be reconstructed.
- All generated identifiers used by Java are positive signed Long values. UTC DATETIME(3) uses insert generation and direct Hibernate LocalDateTime extraction. Chronological pages are zero-based, size 1–100, ordered by occurrence time then event ID. This resolves timestamp ties for display but cannot prove commit order. Offset pages are not a stable concurrent snapshot.

## Atomicity and limitations

The Spring proxy requires an existing writable owner transaction. Validation happens inside it. The internal repository accepts only fresh events, persists and flushes. Flushing can surface pending changes from the entire persistence context. The caller must propagate failures and treat the returned ID as provisional until commit. Never instantiate the implementation directly or catch and suppress mandatory failures.

Only SUCCESS is emitted. DENIED and FAILURE are reserved storage codes. A rolled-back transaction cannot preserve a denial or failure audit record. An independent recorder needs a policy for unavailable target IDs, uncommitted case references, authorization, retries and secondary failures. No such recorder is exposed. A rejected business decision successfully recorded in a future workflow is distinct from an unsuccessful operation.

Hibernate immutability, a package-private repository and no merge, update or delete contract restrict normal application operations. Direct SQL writers with privileges can still alter history. Database privileges, retention, cryptographic tamper evidence and authorization for timeline readers remain separate decisions. No business workflows or public endpoints are connected.

## Verification inventory

The offline run passed 351/351 including 41 event, 3 service, 4 proxy and 2 timestamp tests. The proxy suite uses Spring transaction interception with a mocked JDBC connection. It verifies commit ownership, rollback-only marking, storage failure and rejection outside a transaction. It does not prove physical durability.

The standard suite passed 608/608 (351 independent and 257 database-backed). The 48 audit integration cases passed under both Asia/Kolkata and UTC, including 9 repository, 34 integrity and 5 transaction cases. The isolated database retained three roles, zero transactional fixtures and no invalid relationships.

At Phase 7.8, five separate diagnostics and one successful V12 physical rehearsal brought the verified inventory for that release to 614/614. The historical V11 rehearsal adds 11 distinct cases for 625/625 across milestones. Timezone repeats and manual checks are excluded. Both disposable environments have been retired.

## Repeat verification on the isolated V12 database

Run from `backend/resolveai-api` with the dedicated exported test credentials documented in [system architecture](system-architecture.md#10-testing-strategy). Verify the Oracle client, stop other test writers and confirm the existing V12 baseline before starting a Spring context. Do not start development or use the V11 apply gate. Stop on any mismatch or unexpected SQL error. Preserve sanitized evidence and review any integrity failure before remediation.

```bash
export PATH="/usr/local/mysql-26.7.0-macos15-x86_64/bin:$PATH"
./mvnw -o -Dtest=ResolveAiApplicationTests test
suite=AuditEventRepositoryIntegrationTest,AuditIntegrityIntegrationTest,AuditTransactionIntegrationTest
./mvnw -o -Duser.timezone=Asia/Kolkata "-Dtest=$suite" test
./mvnw -o -Duser.timezone=UTC "-Dtest=$suite" test
./mvnw -o clean test
./mvnw -o -Dtest=IncidentOrderReferenceDiagnosticIT test
./mvnw -o -Dtest=GrnZeroReferenceDiagnosticIT test
```

The historical V11 gate expects 17 tables and is incompatible with V12. Require 48 cases per timezone. The guarded suites use TestDatabaseGuard, TestJwtKey, automatic rollback or transaction templates that always abort test writes. No DELETE privilege is needed. Verify all 12 successful versions, 18 tables, 27 FKs, 80 enforced checks, three roles, zero fixtures and exact V12 DDL after the run.

```bash
mysql --no-defaults --no-login-paths --protocol=TCP -h 127.0.0.1 -P 3306 \
  -u resolveai_test_migrator -p resolveai_test_db <<'SQL'
SELECT DATABASE(), CURRENT_USER(), @@port, @@foreign_key_checks, @@global.foreign_key_checks;
SELECT version, success FROM flyway_schema_history ORDER BY installed_rank;
SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type='BASE TABLE';
SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema=DATABASE();
SELECT COUNT(*) FROM information_schema.table_constraints WHERE table_schema=DATABASE()
  AND constraint_type='CHECK' AND enforced='YES';
SHOW CREATE TABLE audit_event;
SELECT COUNT(*) AS roles FROM `role`;
SELECT (SELECT COUNT(*) FROM audit_event) + (SELECT COUNT(*) FROM business_case)
 + (SELECT COUNT(*) FROM delivery_incident) + (SELECT COUNT(*) FROM app_user)
 + (SELECT COUNT(*) FROM user_role) + (SELECT COUNT(*) FROM supplier)
 + (SELECT COUNT(*) FROM product) + (SELECT COUNT(*) FROM purchase_order)
 + (SELECT COUNT(*) FROM purchase_order_line) + (SELECT COUNT(*) FROM supplier_confirmation)
 + (SELECT COUNT(*) FROM goods_receipt_note) + (SELECT COUNT(*) FROM goods_receipt_line)
 + (SELECT COUNT(*) FROM procurement_invoice) + (SELECT COUNT(*) FROM procurement_invoice_line)
 + (SELECT COUNT(*) FROM inventory_snapshot) + (SELECT COUNT(*) FROM production_requirement)
 AS transactional_rows;
SQL
```

## Separate disposable commit proof

The V12 rehearsal passed 1/1. A late `chk_supplier_name` violation (3819) rolled back both writes after audit flush. Independent readback confirmed the subsequent physical commit. Both restrictive parent delete checks passed (1451). Sanitized evidence was checksum-verified before retirement. The procedure below is for a separately authorized future rehearsal only.

Only after separate approval and provisioning, use a fresh independent loopback MySQL 26.7.0 instance on port 13307 with a new independently verified UUID, FK checks enabled and native FK mode OFF. Require an empty `resolveai_v12_rehearsal` schema and `resolveai_v12_probe@127.0.0.1` with SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX and REFERENCES only on that disposable schema. Never grant those privileges to existing users. No connection to either existing database is permitted for this test.

The opt-in test uses a dedicated Spring JPA context and checks every physical connection. It migrates through V12, forces a late Hibernate flush violation of `chk_supplier_name` after a successful audit insert and requires zero surviving rows. It then commits a case and event, reads them on a fresh physical connection and requires both parent deletes to fail with SQLSTATE 23000, vendor 1451 and their specific FK names. Committed fixtures remain on the disposable instance only. Retire that environment separately after verification. Never rerun on a used schema.

```bash
# Bash, with independently supplied V12_DISPOSABLE_SERVER_UUID already exported
: "${V12_DISPOSABLE_SERVER_UUID:?Missing verified disposable UUID}"
set +x
IFS= read -r -s -p 'Disposable probe password: ' probe
printf '\n'
V12_DISPOSABLE_AUTHORIZED=YES V12_PROBE_PASSWORD="$probe" \
  ./mvnw -o -Dtest=DisposableAuditCommitIT test
unset probe
```

## Warehouse review integration

The [Procurement recorder](warehouse-receipt-review.md) uses RECEIPT_CONFLICT_REVIEWED on GOODS_RECEIPT_NOTE and the typed source WAREHOUSE_RECEIPT_REVIEW followed by a colon and the decision ID. V12 permits this bounded reference without a schema change. The same writable transaction flushes both records. Authorized replay emits no additional success event. Audit failure aborts the owner transaction.

[Phase 7.10 physical acceptance](phase-7-10-acceptance.md) verified one successful event per service-created review, no second event on replay and rollback of both writes after a late business failure. The authenticated reviewer is the USER actor. The audit correlation UUID is independent of the review request UUID. A recorded rejection of a correction is a successful decision. Denied and failed attempts have no independent durable recorder. The four direct JDBC fixtures deliberately bypassed the service and had no audit rows. The database alone cannot enforce this application-level pairing.

## Phase 7.11 receipt review corroboration

The internal [GRN assessment](grn-validity-and-aggregation.md) asks Audit Management to corroborate review IDs in batches of up to 256. The lookup matches the typed source, successful review action, GRN subject and user actor in the caller's snapshot. A missing, mismatched or nonunique successful match prevents reliance on that history. The lookup returns matching attributions only and writes no event. It cannot prove historical permissions or protect against privileged modification.

## Phase 7.13 creation correlation

The internal [creation command](audited-delivery-incident-creation.md) adds INCIDENT_EVIDENCE_CORRELATED with DELIVERY_INCIDENT as subject. A single USER and server correlation UUID bind it to BUSINESS_CASE_CREATED and DELIVERY_INCIDENT_CREATED. The workflow checks the complete triple before commit and on replay. No V12 change is needed.
