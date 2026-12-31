# Phase 7.12 deterministic procurement discrepancy detection

## Ownership and invocation

Incident Management calls the internal synchronous detector with a positive order ID and optional positive line ID. Procurement supplies one immutable order snapshot through `ProcurementDiscrepancySource`. The adapter delegates to [receipt assessment](grn-validity-and-aggregation.md) for the complete order, including review and audit corroboration. A single additional parameterized query reads all supplier statements for that order. Existing composite foreign keys constrain predecessor line and order membership.

The detector opens or joins a repeatable-read transaction. The adapter requires participation. Receipt assessment verifies actual Spring transaction activity, JDBC autocommit off and physical repeatable read before the first data query. All reads use the same transaction-bound datasource and ordinary consistent reads. Compatible writable callers may see their own uncommitted changes. Flush any pending ORM changes before assessment. The clock is sampled once at UTC millisecond precision after retrieval. This is a current assessment, with no historical reconstruction or guarantee of freshness after return.

Unknown orders retain the receipt service's application exception outside repository translation. Unknown lines are rejected after whole-order evaluation. Persistence failures propagate. An empty supplier history means no applicable statement. A missing receipt observation for any order line can withhold all authoritative quantities, even for a selected line.

## Independent decisions

* Keep line, product and unit together. Compute outstanding as the positive part of ordered minus eligible received and excess as the positive part of the reverse difference. Preserve scale-independent comparisons and uncapped BigDecimal values. No conversions, invoice quantities or subtotal substitutions.
* Receipt review uncertainty takes precedence over insufficient evidence under the existing rules. Keep reasons, document IDs, receipt lines, contributing lines and review IDs. Withhold differences when quantity is unknown. Determinate zero means no eligible units, without asserting physical non-delivery.
* Group supplier rows by line and type. Check persisted supplier and simulation context. Every explicit predecessor must exist with the same reference, scope and type and lower revision. Revision gaps are allowed. Strict increase excludes cycles. Broken cross-group links invalidate both ends. Multiple successors or independent leaves prevent effective selection, even for equal amounts. Retain IDs, predecessor links, revisions and issues. Never infer shipment identity, sum claims or select by time.
* Compare a single effective delivery claim against receipts using signed claim minus received. A timestamp on a claim has no timing effect. Supplier ambiguity leaves receipt facts intact. The PARTIAL_DELIVERY finding requires positive partial receipt and a claim exactly covering the order line.
* A separate effective commitment is pending before its promise, due at equality and elapsed afterwards. POTENTIAL_DELAY requires elapsed time, outstanding order quantity and receipts below the promised quantity. A covered partial commitment cannot establish delay on the balance. Date-only GRNs cannot prove contractual lateness.
* Preserve simultaneous findings in declaration order and sort lines by ID. No finding establishes supplier fault or authorizes action.

## Simulated acceptance examples

| Ordered 1,000 unless stated | Result |
|---|---|
| Claim 1,000 and eligible 700 | Outstanding 300, claim exceeds receipt, partial delivery |
| Further independent 300 | Fully received, claim matches, no automatic resolution |
| Eligible 700 without a claim | Partial position only |
| Claim 700 and eligible 1,000 | Claim below receipt by 300 |
| Eligible 1,200 | Excess 200 |
| Claim with missing GRN | Undetermined, no numeric gap |
| Only excluded lines with complete evidence | Eligible zero, outstanding 1,000 |
| Linked duplicate receipt | Count canonical receipt once |
| Pending replacement or unresolved review | Withhold quantity until authoritative assessment |
| Competing claims and eligible 700 | Ambiguous comparison, outstanding 300 |
| Uncovered 1,000 commitment and eligible 700 | Pending, due or elapsed with potential delay |

## Boundaries

No persistent incident, case, evidence, audit, scheduling, payment, impact or AI operation. No new authorization grant or external API. A future caller must enforce access, revalidate current evidence and design transactional deduplication and mandatory audit before acting. Persisted simulation flags establish consistency only. Current storage cannot distinguish cumulative statements from independent shipments. Complete order history is materialized in memory. Guarded integration coverage requires separate isolated MySQL execution.
