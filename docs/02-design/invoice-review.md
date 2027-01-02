# Phase 7.20 · Human approval and invoice review

## Decision boundary

The first actionable recommendation is REQUEST_FINANCE_REVIEW. The Procurement Executive who opened the case can refer a currently recommended invoice from the incident workspace. Incident Management verifies ownership, the OPEN partial delivery and case, current evidence and the plan under transaction locks. It passes a transaction-bound referral to Approval. The browser cannot select a reviewer, invoice, actor, scope or simulation flag.

The configured Finance user must be active, independent of the requester and uninvolved in warehouse recording and review for the order. Approval creates a review and a scoped REVIEW_INVOICE assignment together. The requester is recorded as the assignment initiator. The configured assignee is a deployment policy, without a user-controlled grant or reassignment endpoint. The Finance role alone gives no access to someone else's review. Finance gains no general incident access.

Procurement compares a single invoice line against the same order line and independently eligible receipts in the product unit using exact decimal comparison. Multiple invoice lines on either side, missing invoices or inconsistent context block processing. A missing eligible quantity stays unknown. Receipt conflicts require review. A supplier claim cannot replace a receipt. Only a determinate three-way match allows approval.

| Current state | Human decision | Next state |
|---|---|---|
| PENDING_REVIEW | START | UNDER_REVIEW |
| UNDER_REVIEW | APPROVE with MATCHED evidence | APPROVED |
| UNDER_REVIEW | REJECT | REJECTED |

Every step requires a single-line reason of 1–500 characters and the version of the displayed evidence. Terminal states have no outgoing transitions. The demonstration stays pending until a separate human acts. At 700 eligible units against 1,000 ordered and invoiced, approval is blocked. After another eligible 300 the reviewer must reload. The original decision evidence remains visible. Matching quantities never trigger automatic approval.

A quantity match alone cannot authorize approval. The invoice must have an unambiguous supplier and invoice number, a source reference, a supported currency, a positive total and complete amounts. For the supported single-line case the exact unit price times billed quantity must equal the line amount and header total without rounding. These checks restrict review decisions only. V8 preserves contradictory invoices unchanged. Detail returns financialChecksPassed and evidence.financial with string identifiers, source number, date, reference, currency, total, price, amount and uniqueness indicator. Financial fields participate in the evidence version and decision history.

The PO does not record agreed pricing or a contract currency. Finance must verify those independently. The service cannot establish tax, freight, payment terms or liability. Approval records human review only. No payment, supplier contact, incident closure or authority over other recommendations follows.

## Persistence and safety

V14 contains invoice evidence but has no durable review state, assignment or decision ledger. The approved [V15 migration source](../../backend/resolveai-api/src/main/resources/db/migration/V15__invoice_review.sql) adds three tables, ten restrictive foreign keys and ten checks. Validate the DDL on an isolated MySQL instance before deployment. Keep historical physical suites pinned to their approved migration targets.

Commands reject ambient transactions and check actual writable repeatable-read isolation. Referral rechecks its routing hint after locking source records. Decisions lock current membership, the assigned review and assignment, then the receipt and PO ranges and invoice evidence before consistent reads. A version digest covers the reconciliation projection. The final update also checks assignment validity and the expected previous state. A unique invoice key prevents duplicate reviews. Same-scope replay returns the current summary while eligibility holds. One outgoing decision per state and a unique audit link protect the ledger. Lock failures must surface without automatic replay.

A request stores its evidence and mandatory request audit. Each transition stores its reason, actor, evidence snapshot and mandatory audit ID in the same transaction. Audit or history failure rolls back the command. Authenticated command policy denials are audited separately after rollback. Transport failures, rejected authentication and malformed inputs are outside that guarantee. The projection digest is neither a signature nor a complete copy of supplier documents.

## REST and manual verification

Use JSON and a current bearer token. All paths below begin with /api/invoice-reviews. IDs and quantities are strings. Successful operations return HTTP 200.

| Method and suffix | Caller | Contract |
|---|---|---|
| POST /requests/{incidentId} | Procurement creator | Send {"action":"REQUEST_FINANCE_REVIEW"}. Receive reviewId, invoiceId and status. |
| GET collection | Finance | Optional after cursor is the last reviewId from the previous page. Returns items in ascending ID order, up to 50, and hasNext. |
| GET /{reviewId} | Assigned Finance | Returns review, current evidence, evidenceVersion and history with decision evidence, reason, UTC time and audit ID. |
| POST /{reviewId}/decisions | Assigned Finance | Send decision, reason and evidenceVersion. Returns the updated summary. Refresh details before another step. |

Expect 400 for malformed input, 401 for missing authentication, 403 for role or independence failures, 404 for hidden resources and 409 for stale evidence, unsupported scope or invalid transitions. On server failure verify the persisted state before any further action.

Import the [Postman collection](../postman/invoice-review.postman_collection.json) only for an authorized isolated run. Use the existing authentication flow and put short-lived tokens in local Vault entries resolveai-procurement-token and resolveai-finance-token. Set incidentId locally. Before each write set the local confirmAction to the exact action and supply a non-sensitive reason for decisions. Send one request at a time. Read detail again after START and after receipt changes. Use separate fixtures for rejection and approval. Never export populated environments or responses.

## Activation and verification

Keep the HTTP controller disabled until migration and restricted access checks pass. Only then configure resolveai.approval.enabled=true and resolveai.approval.finance-user-id with a trusted account ID. Release the Angular workspace with the enabled API. No secrets belong in configuration tracked by Git.

Verify existing source locking and audit rights. Review SELECT and INSERT on the three new tables and the minimum UPDATE rights needed for the review lock and state fields. No decision edits, deletion or administrative privileges are required by the application.

## Isolated verification

V15 must be exercised both from empty storage and over a populated V14 baseline. The disposable IsolatedInvoiceReviewIT runs only with the private operator launcher. It verifies repeated and concurrent referrals, inaccessible reviews, mismatch rejection, stale receipt evidence, mandatory audit rollback, conflicting terminal actions, inconsistent monetary evidence with human rejection, withdrawn assignment and revoked membership. The primary demonstration remains separate from these explicitly simulated Finance decisions.

The observer must identify the two worker connections and distinct InnoDB transactions with granted and waiting record locks on the GRN order range or review primary key as applicable. Elapsed time is insufficient. Preserve all original V14 rows and history through upgrade, compare fresh and upgraded review definitions, then verify every FK, audit linkage and cleanup after the scenario.

One invoice can have one review and one assigned reviewer. The queue index orders work by user, active flag and review. The composite assignment key binds each decision to its reviewer. The unique outgoing transition and audit keys reject duplicate entries. The runtime has no decision or audit UPDATE or DELETE. This is application and permission enforced append-only history. It does not prevent an administrator from altering data. Foreign keys alone cannot corroborate the action or case on a linked audit event.

The existing four rollback-only InvoiceReviewIntegrationIT cases require the separately authorized V15 standard test schema and TestDatabaseGuard. Do not redirect that guard or start a Flyway-enabled application against an unapproved database. See the [Phase 7.20 acceptance record](phase-7-20-acceptance.md) for verification results and the scope of manual review.
