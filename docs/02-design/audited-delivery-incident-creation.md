# Phase 7.13 — Audited delivery incident creation

## Internal command

Incident Management owns `DeliveryIncidentCreator.create(order, line)`. Both IDs must be positive. No caller supplies an actor, discrepancy result, case, source list, simulation flag, audit action or correlation UUID. There is no HTTP route, automatic queue or Angular workflow.

Only a trusted authenticated active Procurement Executive with the matching authority and current IAM membership can initiate. The PO creator may report a discrepancy. A warehouse recorder or reviewer anywhere in the order history cannot initiate, even after changing roles. This conservative order-wide check includes excluded and superseded documents because the assessment uses the complete order. Simulation is derived from persisted data. The existing flags can establish internal consistency but cannot authenticate an ingestion origin. Until stronger independent provenance exists the simulated self-involvement exception stays closed. Independently initiated, consistently simulated fixtures are supported.

## Serialization and snapshot

1. Reject ambient transactions. Create a fresh writable repeatable-read owner through the Spring transaction manager and check physical isolation, autocommit and read-only state. No prior caller snapshot or independent nested reads are used.
2. Verify current IAM membership under a shared lock before source lookup. Both the initial and final checks are shared and compatible with warehouse authorization. Use current locking reads before the first ordinary snapshot. Procurement locks the complete order range of GRNs through `idx_grn_order_supplier` in supplier and GRN order. The supplier is fixed by the order FK. The secondary index includes the clustered ID. Take the exclusive PO lock after the GRNs to match warehouse review's GRN-first protocol. This serializes all line commands for the same PO, including different lines.
3. Protect supplier, PO lines, products, confirmations, receipt lines and review histories with shared reads. InnoDB repeatable-read range protection and restrictive FK parent locks cover source insertion. Read historical recorder and reviewer IDs under lock. Recheck actor and current IAM assignment, then lock the incident range on V11's order index. No earlier nonlocking query can supply an old assessment.
4. Read all candidates and rerun [detection](procurement-discrepancy-detection.md) against this transaction. Validate actual contributor and claim membership. Persist through the owning modules. Corroborate evidence and audit before commit. Any failure aborts the owner. Report deadlocks, timeouts and constraint failures to the caller. No automatic retry or recovery in a failed transaction.

The protocol coordinates participating commands and the existing warehouse writer. There is no database-wide active uniqueness constraint. Range overlap, FK checks, concurrent ingestion and different lock plans can cause waits or deadlocks. Direct SQL or future writers must respect the protocol. Physical behavior and actual locking permissions require separate verification.

## Eligibility and replay

- Scope is the exact PO, explicit line and PARTIAL_DELIVERY type. Reject PO-wide overlap, multiple same-line candidates and any resolved occurrence for that line. Never infer recurrence or choose the newest record.
- REVIEW_REQUIRED covers conflicting receipt assessments or ambiguous claims. INSUFFICIENT_EVIDENCE covers insufficient receipt evidence or missing effective claims. Other unsupported results, including potential delay alone and a covered order, return NO_SUPPORTED_DISCREPANCY. These paths change nothing.
- For a supported finding, create a new OPEN case with a random uppercase PD case number and the authenticated creator. Create one OPEN, UNASSESSED incident. Never share a case across lines. An eligible replay returns ALREADY_OPEN only for one OPEN case with the single matching member, corroborated creation audit and matching scoped historical evidence. Preserve the historical claim and contributors when additional eligible sources arrive.
- An order of 1,000 with a claim of 1,000 and eligible receipt of 700 supports one incident. An additional independent 300 removes the finding. The existing OPEN incident, case, references and audit remain unchanged. No closure, approval, invoice action or payment follows.

## Evidence and audit

Procurement rechecks order, line, supplier, effective claim and exact contributing GRN-line membership. Evidence Management appends VALID observations in deterministic source order for the PO, PO line, delivery claim, distinct contributing GRNs and distinct contributing receipt lines. One receipt with one line yields five observations. VALID for a claim means a verified statement exists, never proof of physical delivery. References do not freeze source payloads. Replay validates historical membership without replacing the original observations.

One server-issued UUID groups BUSINESS_CASE_CREATED, DELIVERY_INCIDENT_CREATED and INCIDENT_EVIDENCE_CORRELATED. Each successful USER event carries the initiating user, case, PO line source and PARTIAL_DELIVERY detail. The first subject is the case and the others identify the incident. Replay and no-op outcomes append no creation events. Failed attempts have no separate durable event.

## Verification boundaries

V14 remains unchanged. Guarded rollback integration checks use the isolated test profile. The separate DisposableDeliveryIncidentIT requires a fresh authorized V14 rehearsal target, the existing L4 identity and observer guards and explicit INCIDENT_DISPOSABLE_AUTHORIZED=YES. Never point it at an application database. Prepare privileges and execution only after approval.

Physical cases require independently committed fixtures, bounded release and independent worker outcomes, engine-transaction lock evidence and post-transaction readback. Same-line, different-line and rollback races require the GRN order index. A changing receipt writer holds the original GRN primary lock and adds 300 before releasing. The waiting creator must observe the new receipt. Separate checks cover replay, disappearance, late audit rollback and named evidence constraint failure. None of these physical outcomes follow from offline compilation.
