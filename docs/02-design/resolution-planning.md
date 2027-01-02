# Phase 7.19 — Recommendation and resolution planning

The [MVP planning requirement](../01-understand/mvp-scope.md#feature-6-resolution-planning)
is implemented as a read-only preview for an open partial-delivery incident.
Incident Management checks ownership and obtains the validated investigation
in the existing repeatable-read transaction. ResolutionPlanner in Investigation
maps those immutable findings to a fixed sequence. It reads no repositories,
makes no external calls and performs no quantity calculations.

## Decision order

1. Require the historical incident finding. A source scope or timing conflict
   returns only a reconciliation step. Review unresolved receipts or supplier
   history before proposing supplier clarification.
2. A supported current partial delivery with a recorded claim and eligible
   receipts suggests preparing a neutral request for dispatch evidence and
   the expected balance date. An outstanding quantity alone prompts a terms
   check. A zero gap prompts delivery verification, never automatic closure.
3. Obtain a new stock observation for stale, missing or conflicting balances.
   Reconcile ambiguous demand, units and deadlines. Check inbound completeness
   and allocation separately. A conditional 200-unit shortage does not prove
   operational loss or justify an automatic escalation.
4. Locate missing invoice evidence or refer existing evidence for independent
   Finance review. This never indicates an existing approval or changes status.

The Angular incident workspace renders the returned steps, reasons and finding
codes in order. An older response without the array displays an unavailable
message. Duplicate actions or uncited steps fail the detail consistency check.
The plan shares the investigation evaluation time. Other panels may refresh
independently.

## Boundaries and verification

The preview is recomputed on read. There is no durable plan identity, approval
request, audit write, supplier message, invoice decision or incident transition.
Any future adoption must revalidate current authority and evidence and record
the decision atomically. No external AI provider or schema change is required.

Use the isolated guarded IncidentApiIntegrationTest for ownership, history and
the 700-to-1,000 transition. In a separately authorized populated simulation,
check that clarification gives way to delivery verification, a stale balance
prompts a new count, the historical timeline stays intact and Finance review
remains independent. Do not use the development database for fixtures.

See the [Phase 7.19 acceptance record](phase-7-19-acceptance.md) for results.
