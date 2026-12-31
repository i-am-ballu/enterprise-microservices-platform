# Phase 7.10 Warehouse receipt review

[V14](../../backend/resolveai-api/src/main/resources/db/migration/V14__create_warehouse_receipt_review_table.sql) and the [ER contract](database-er-diagram.md#phase-710-warehouse-receipt-review-v14) passed isolated and development verification. See the [acceptance record](phase-7-10-acceptance.md) for deployment evidence and test counts.

## Decision scope

Procurement preserves a complete-document reassessment of one existing GRN revision. Each decision appends the next review revision. A reassessment preserves every earlier decision and never selects the effective receipt quantity by timestamp or ID. The source, any incident-linked observations and their validity codes remain unchanged. Neither generated IDs nor timestamps resolve conflicts. A decision alone never establishes countability or a verified quantity of zero.

| Outcome | Reason | Related document |
|---|---|---|
| CONFIRMED_RECEIPT | RECEIPT_VERIFIED | None |
| CONFIRMED_DUPLICATE | DUPLICATE_DOCUMENT | Canonical original |
| CONFIRMED_REPLACEMENT | CORRECTION_VERIFIED | Explicit predecessor |
| REJECTED_CORRECTION | CORRECTION_REJECTED | Original targeted by rejected attempt |
| UNRESOLVED | CONFLICTING_RECEIPT_DETAILS or AMBIGUOUS_RECEIPT_LINES | Optional |
| INSUFFICIENT_EVIDENCE | MISSING_REQUIRED_EVIDENCE | Optional |

SQL enforces the pairings and presence rules, unique requests and revisions, canonical UUID shape, positive references and restrictive relationships. Java validates the full UUID before CHAR storage and uses positive Long IDs. The database does not authenticate reviewers, guarantee contiguous history or prevent privileged SQL changes.

The recorder requires the same supplier, order and simulation context. A standalone ACCEPTED or POSTED source can be confirmed. A subsequently discovered duplicate may point to an original without changing the GRN. Never count a duplicate independently. A replacement must match the actual whole-document supersession, including a higher same-number revision. Confirming a replacement cannot make a cancellation or reversal countable. A REJECTED attempt carries no source successor link and never invalidates its original.

Only simple direct relationships are supported for affirmative decisions. Reject chains, canonical retargeting, duplicate reversal and conflicting successor relationships. Uncertain observations can retain a related document without asserting an effective edge. This limited policy does not validate arbitrary graphs. Hold the complete document in uncertainty for material ambiguity, including ambiguous individual lines. Neither the absence of review nor an affirmative decision proves complete assessment. Durable conflict handling, individual-line review and arbitrary graph resolution remain deferred.

## Authorization and atomicity

The package-private recorder requires a writable Spring owner transaction. Obtain an authenticated UserInfo principal and Warehouse Manager authority from the existing security context. IAM rechecks active membership with a shared locking read through commit. No reviewer ID comes from the command. Require an independent reviewer for real records, including the related receipt. For simulated self-review, check stored GRN, PO and supplier flags. This assumes trustworthy source ingestion. No client flag is accepted.

Lock both GRNs by ascending ID before rechecking the request and revision. Locking reads use the same transaction connection and see current rows even after an older consistent read. The owner must supply existing persisted receipts. Submit one decision per short transaction. The initial expected revision is zero. Every next revision follows a validated contiguous sequence. Identical authorized UUID replay returns the original ID even after reassessment. Compare reviewer, document, expected revision, reason, outcome, related receipt, evidence and simulation. Conflicting reuse and stale decisions fail. Independent GRNs can race for the same new UUID. The unique key is the last defense. Lock conflicts, deadlocks and duplicate-key failures abort the transaction. Never continue in a failed transaction. Any subsequent retry needs a fresh authorized transaction and the same request.

Mandatory success auditing uses a distinct correlation UUID. A rejected correction is still a successfully recorded decision. No separate failed-attempt recording exists. No operational caller, REST endpoint, automation, incident resolution, financial action or quantity calculation is enabled.

## Persistence and verification

The package-private repository appends and flushes new decisions. It returns per-GRN history in revision order and related-document, evidence or reviewer history in UTC review-time and ID order. Pages contain 1–100 decisions. Database-generated DATETIME(3) values are read directly as LocalDateTime in UTC. Ordering does not guarantee stable pages across concurrent inserts.

The isolated rollback suites used TestDatabaseGuard and TestJwtKey. They checked named CHECK, duplicate, missing-parent and restricted parent-update errors (3819/HY000, 1062/23000, 1452/23000 and 1451/23000 respectively). Timestamp and integration coverage passed under Asia/Kolkata and UTC. Keep the guard’s database settings unchanged. The first explicit Flyway target override was refused. The guarded context tests applied V14 with the existing test profile.

## Physical contention and observer correction

The first disposable environment stopped during Flyway history locking with 1142/42000. The nine context errors executed zero business cases. A fresh instance used a restricted probe with table-specific UPDATE on Flyway history. No existing account received new privileges.

In the next rehearsal, eight cases passed. During cross-GRN UUID reuse, the direct thread-to-connection join found no matching edge before its deadline. The assertion released the winner but skipped collection of the contender’s result. Aggregate wait counts and elapsed query time could not identify that dependency.

Three targeted diagnostics separated replay from cross-GRN reuse by the same and different reviewers. All three business outcomes and physical dependencies were observed. The strict thread observer passed only the replay control. Both cross-GRN observations contradicted its blocking-thread attribution assumption. The internal MySQL cause remains unknown. These runs are investigation evidence only.

The corrected test observer joins both ends of an InnoDB wait to distinct current transactions and to their exact engine lock IDs and transaction IDs. It checks the two worker connection IDs, requesting LOCK WAIT and blocking RUNNING states, schema, table, index, and WAITING and GRANTED RECORD locks. Thread mappings remain diagnostic. The eight-second monotonic deadline and 25 ms polling interval remain unchanged. Bounded cleanup releases the winner and collects both outcomes even on observation failure. Missing contention, observer errors, deadlocks and timeouts cannot substitute for the exact business result.

| Race | Verified table and index | Required outcome |
|---|---|---|
| Two managers, same expected revision | goods_receipt_note / PRIMARY | WarehouseReviewConflictException with `Stale review revision` |
| Identical authorized request | goods_receipt_note / PRIMARY | Original review ID and one audit event |
| Same UUID across GRNs | warehouse_receipt_review / uq_receipt_review_request | WarehouseReviewConflictException with `Request already used` |
| Winner rolls back | goods_receipt_note / PRIMARY | Waiter commits the first surviving revision and its audit |

In the successful cross-GRN run, both reported thread IDs mapped to the waiter. The engine edge independently identified the two distinct worker transactions. Only the test harness changed its attribution strategy. The four races exercise specific interleavings. They do not guarantee freedom from all deadlocks or arbitrary relationship cycles.

## Rehearsal isolation

`DisposableWarehouseReviewIT` is opt-in and requires a separately authorized fresh empty disposable MySQL instance. The harness checks each connection’s schema, account, UUID, loopback port, version, UTC and FK settings. A restricted probe performs migration and fixture operations. A separately authorized private administrator socket runs fixed read-only observation SQL outside business transactions. Never give the probe global administrative privileges or run the suite against an existing application schema.

The diagnostic IT retains the retired investigation instance’s identity guard. It is historical and cannot be used as a general-purpose runner. All V14 disposable instances have been retired. No credentials, server storage or private logs are required to read this record.

## Phase 7.11 read boundary

The [Procurement assessment](grn-validity-and-aggregation.md) checks all revisions and receipt relationships before using the highest consistent revision. Unsupported or contradictory evidence prevents authoritative aggregation. The recorder and its mandatory audit transaction are unchanged.
