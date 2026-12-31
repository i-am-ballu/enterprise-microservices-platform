# Phase 7.11 — GRN validity, evidence conflict assessment and received quantity aggregation

Procurement implements an internal snapshot calculation on V14. [Development acceptance](phase-7-11-acceptance.md) covers the verified release. No V15, workflow, public endpoint, grant or new dependency. This is an assessment of persisted evidence. Operational aggregation still requires trusted complete ingestion, durable conflict handling and an authorized review workflow. A determinate result does not certify completeness of upstream records.

## Contract

Assess an existing positive PO ID and optionally one positive PO-line ID belonging to it. Retrieve the entire PO before projection. Preserve ordered quantity, product ID and PO-line unit snapshot. Never combine lines or cap over-receipts. Only warehouse evidence contributes. Supplier claims, invoice quantities, stock, incident evidence validity and demand are separate facts.

A line with no receipt evidence is insufficient. A complete excluded line can establish zero eligible units within the dataset, never physical receipt of zero. REVIEW_REQUIRED outranks INSUFFICIENT_EVIDENCE, which outranks DETERMINATE. Retain both types of reasons. Confirmed subtotals omit uncertain documents. Only a determinate assessment exposes authoritative quantities.

## Safety boundary

Use a single repeatable-read transaction with ordinary nonlocking JDBC projections. Never infer current state from generated identifiers, timestamps or page limits. This calculation writes nothing and grants no access. Trusted callers must authorize their operation and revalidate evidence under appropriate concurrency protection before acting. Existing mandatory audit obligations remain unchanged.

## Snapshot and module boundaries

`ReceiptAssessmentService.assess(orderId, poLineId)` lives beside the package-private Warehouse Review types so it reuses the V14 decision and source validators without exporting them. A null line selector means the complete order. Unknown order, unrelated requested line, detached child or unreadable row fails the call. No partial assessment is returned on a query failure.

Spring starts a read-only REPEATABLE_READ transaction or joins the caller's transaction. The service checks actual Spring transaction activity, JDBC autocommit off and repeatable-read isolation before reading. A compatible writable owner may participate. Reads see its established snapshot and its own JDBC-visible writes. Unflushed entity changes are outside this contract. The service takes no locks for future mutation and exposes no authorization bypass to an external caller.

The Procurement reader loads the PO and supplier, PO lines and products, all GRN headers and lines, and complete review history including inbound associations. JDBC projections avoid locking queries and stale managed objects. Audit Management checks batches of up to 256 typed review references for a unique matching successful user event with the recorded actor and GRN. No audit details are returned. This corroborates attribution, without proving tamper resistance or reconstructing historical role membership.

## Decision rules

- Derive simulation from the PO. Check supplier, products, documents and reviews. A mismatch prevents a definitive answer. Matching flags alone cannot authenticate provenance.
- Require complete source identity, positive quantities on countable lines, receipt date, persisted recording time, line membership and at least one line per document. Both statuses must be ACCEPTED or POSTED. Cancelled, reversed and rejected records contribute nothing. A review cannot revive them.
- Distinct source numbers with equal dates and quantities may be independent. MySQL collation groups same-number candidates. Unexplained competing revisions require review. Repeated locators or repeated PO lines without independent locators hold the whole document. Locators are evidence, never database uniqueness guarantees.
- Validate decisions from revision one through the last with no gap. Check outcome/reason, target, actor, scope, simulation and mandatory audit. Operational evidence-linked decisions remain unsupported. Reject duplicate reversal and canonical retargeting. An invalid revision blocks the entire decision history. Never fall back or choose by timestamp.
- CONFIRMED_RECEIPT permits normal validation. An explicit source duplicate or CONFIRMED_DUPLICATE excludes that document. CONFIRMED_REPLACEMENT requires an explicit direct predecessor. Replace every original line, including lines omitted from the successor. A confirmed cancellation or reversal can exclude both. Earlier recording time is invalid. Equal millisecond timestamps rely on the explicit persisted predecessor relationship and consistent revision order for a same-number correction.
- REJECTED_CORRECTION excludes the separate rejected attempt and leaves the otherwise valid original intact. UNRESOLVED and INSUFFICIENT_EVIDENCE hold affected documents. An unconfirmed correction, cycle, competing successor, chain or unsupported graph prevents a definitive assessment. Uncertainty propagates through connected receipt dependencies.
- Evaluate the entire order even for a line query. Conservatively withhold authoritative results across the order for material document uncertainty. Project only selected line quantities. No observation for a requested line is insufficient. Report all document IDs, receipt line IDs, excluded line IDs, review references and reasons. Preserve over-receipt and exact BigDecimal sums.

## Verification and limits

The isolated integration suite uses the existing guarded test profile and rollback fixtures. It includes actual supplier claims and invoice lines to demonstrate exclusion. All eight guarded MySQL cases passed under Asia/Kolkata and UTC, including a weaker outer transaction, independent visibility and an unaudited review. The reader returns an empty optional for an absent order. The service raises the unknown-order error outside Spring repository exception translation. Unrelated persistence failures propagate unchanged.

The reader materializes one order and its complete history. Measure large histories before exposing operational access. No external completeness guarantee, ingestion workflow, durable conflict queue, snapshot persistence, incident transition, financial action, AI investigation or HTTP/Angular surface is added.
