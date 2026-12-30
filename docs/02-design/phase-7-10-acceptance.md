# Phase 7.10 acceptance — Warehouse Receipt Review foundation

Development and isolated verification passed on MySQL 26.7.0 through V14. The development migration completed on 30 December 2026. This record covers the [internal Procurement recorder](warehouse-receipt-review.md), [schema](database-er-diagram.md#phase-710-warehouse-receipt-review-v14) and [transaction boundaries](system-architecture.md#phase-710-warehouse-receipt-review). Publication remains subject to owner approval.

## Unique automated inventory

| Coverage | Passed |
|---|---:|
| Database-independent standard cases, including 38 observer tests | 500/500 |
| Database-backed standard cases | 389/389 |
| Incident FK diagnostic | 3/3 |
| GRN integrity diagnostic | 2/2 |
| **Fresh L5 execution** | **894/894** |
| [Historical V11 physical rehearsal](phase-7-7-acceptance.md) | 11/11 |
| [Historical V12 physical transaction rehearsal](phase-7-8-acceptance.md) | 1/1 |
| Corrected V14 physical acceptance | 9/9 |
| **Unique automated total** | **915/915** |

Surefire reported 889 standard cases across 75 classes. The standard suite and both separate diagnostics had no failures, errors or skips. Warehouse Review integration passed 64/64 under Asia/Kolkata and 64/64 under UTC. Repeated runs, the earlier 851-case baseline, failed setups and targeted investigation runs add no cases to the total. Isolated postflight preserved three permanent roles, zero transactional fixtures and zero orphans.

## Physical acceptance

The corrected nine-case suite passed on a fresh disposable server with Maven exit 0. Independent readback established rollback of both writes after an audit flush and a late duplicate purchase-order number (1062/23000, `uq_purchase_order_number`). A fresh transaction committed both records. Four separate parent deletions failed with 1451/23000 under `fk_receipt_review_grn`, `fk_receipt_review_related_grn`, `fk_receipt_review_evidence` and `fk_receipt_review_reviewer`.

All four [physical contention cases](warehouse-receipt-review.md#physical-contention-and-observer-correction) demonstrated the expected engine dependency and independently verified worker outcomes after an older repeatable-read snapshot. The cross-GRN thread attribution discrepancy was reproduced. Its internal cause is unconfirmed. The observer correction preserved production locking, business exceptions and the observation deadline.

Disposable postflight found nine committed reviews. Each of the five service-created reviews had exactly one matching success audit. Four direct JDBC fixtures had none. All 17 simulation comparisons matched. There were no duplicate request IDs or revisions, orphan relationships, unfinished transactions, outstanding waits, deadlocks or lock-wait timeouts. An evidence-packaging script variable collision was resolved using the existing results without another rehearsal. Sanitized records were verified before retirement.

## Deployment and preservation

| Inventory | Development before V14 | Development and isolated after V14 |
|---|---:|---:|
| Successful Flyway migrations | 13 | 14 |
| Tables including Flyway history | 19 | 20 |
| Foreign keys | 28 | 32 |
| Enforced CHECK constraints | 88 | 100 |

V14 Flyway checksum `-1260514716`. Migration SHA-256 `b5ccd2584b79a1927bbe726ca5e590ea6af6cac25e869d179345426fb3307f72`. V1–V13 remained byte-identical. The new InnoDB table has 11 columns, four restrictive foreign keys, twelve enforced checks, two unique and three nonunique secondary indexes. No seed rows were added.

The operator stopped the previous application and excluded writers before the private administrator-assisted V13 backup. Verification covered 19 table definitions, row counts, completion, SHA-256 and the business fingerprint. No physical restore was rehearsed. The offline executable matched all 14 source migrations and both configuration files. A single guarded startup targeted development V14. Flyway, JPA initialization, loopback listener ownership and HTTP 200 UP were verified. The original MySQL process and JWT file metadata were preserved.

Independent postflight compared original migration history, IAM assignments, counts, columns, indexes, keys, checks and FK definitions. All 18 existing application tables retained the same aggregate data fingerprint before backup, after backup, after packaging, immediately before startup and after migration. Three active demo users, three roles and three assignments remained. All 32 physical relationships had zero orphans and the review table was empty at postflight. These findings describe the deployment checkpoint.

## Operator-attested Postman verification

| Cases | Observed result |
|---|---|
| AUTH-01, 04, 07 | Three successful logins, HTTP 200 |
| AUTH-02, 05, 08 | Current identities matched Procurement Executive, Warehouse Manager and Authorized Finance User respectively, HTTP 200 |
| AUTH-03, 06, 09 | Authenticated default-deny probes returned HTTP 403 |
| AUTH-10, 11, 12 | Missing authentication, incorrect password and invalid token each returned HTTP 401 |
| HEALTH-01 and HEALTH-02 | Public health before and after returned HTTP 200 UP |

The operator attested to 12/12 IAM checks and 2/2 health checks, 14/14 manual requests in total. The final recording corrects two HTTP 200 transcription errors to 403 for AUTH-03 and 401 for AUTH-12. The private archive retains the incomplete and erroneous recordings and both correction notes. Corrections executed no HTTP requests. Evidence review checked the record and its integrity. It did not independently replay the requests. These manual checks are separate from the automated count.

## Security, compatibility and remaining work

- An authenticated active Warehouse Manager must retain current IAM authority. Real receipts require independent review. Simulated self-review depends on verified stored context and trustworthy ingestion. The writable owner transaction commits the decision and [mandatory success audit](audit-management.md#warehouse-review-integration) together. No independent failed-attempt audit exists.
- The [optional evidence link](evidence-management.md#warehouse-review-boundary) is physically enforced. The recorder rejects operational evidence associations until cross-module validation exists. Source status, evidence validity, review outcome and future quantity eligibility remain separate.
- No Warehouse Review REST API or Angular integration was implemented or manually tested. No automated conflict queue, line-level adjudication, quantity aggregation, incident resolution, invoice approval, payment action or AI investigation was enabled. Application-level append semantics cannot prevent privileged database edits.
- Flyway warned that MySQL 26.7 exceeds its verified range through 9.4 and that `initSql` is deprecated in favor of an after-connect callback. Hibernate also warned about explicit dialect selection in regression. Review compatibility and UTC initialization before future upgrades.
- Development verification does not establish production deployment or recovery readiness. Keep private backups, launchers, logs, authentication material and evidence archives outside Git.
