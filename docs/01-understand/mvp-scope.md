# ResolveAI — MVP Scope

## 1. MVP Objective

Build an autonomous, evidence-based procurement incident
resolution platform for small manufacturing businesses.

The MVP must demonstrate one complete workflow:

Detect -> Investigate -> Assess Impact -> Plan -> Request Approval
-> Coordinate -> Verify -> Close.

## 2. Primary User

Procurement Executive.

Supporting roles:
- Warehouse Manager.
- Accounts and Finance Executive.

The Procurement Executive is the primary incident user. Supporting
roles contribute receipt evidence and invoice review as applicable.

The first release uses simple role-based authorization with these
responsibilities:

- Procurement Executive: investigates incidents and coordinates
  resolution.
- Warehouse Manager: updates receipt records.
- Authorized Finance User: handles invoice review and approval or
  rejection decisions.
- AI: provides recommendations and explanations only. It cannot perform
  actions requiring human authorization, bypass role-based permissions,
  approve or reject invoices, or change invoice approval status.

Separate dashboards for every role are not required.

## 3. Core MVP Features

### Feature 1: Business Dashboard

- Display open incidents.
- Display incident priority and status.
- Show pending approvals.
- Show recently resolved incidents.
- Provide access to incident details.

### Feature 2: Business Record Ingestion

Support structured demo records for:
- Purchase orders.
- Supplier delivery confirmations.
- Goods receipt notes.
- Supplier invoices.
- Production requirements.
- Supplier communications and simulated events.

Evidence meaning: Purchase Orders show what was ordered; supplier
confirmations show what the supplier stated or committed; dispatch
evidence supports shipment claims; valid Goods Receipt Notes (GRNs)
show what the warehouse recorded as received; invoices show what the
supplier requests payment for. Supplier confirmation and dispatch
evidence never count as warehouse receipt.

Document upload and extraction can be introduced as a controlled
part of the MVP after the core workflow is working.

### Feature 3: Incident Detection

Detect:
- Partial delivery.
- Quantity mismatch.
- Duplicate invoice.
- Potentially delayed delivery.
- Production shortage risk.

Detection must use available business records and explicit rules.
Duplicate-invoice and delayed-delivery scenarios are future extensions,
not mandatory for the first live demo.

### Feature 4: Evidence-Based Investigation

- Collect related business records.
- Identify conflicting information.
- Show supporting evidence.
- Distinguish confirmed facts from assumptions.
- Explain missing information and uncertainty.
- Treat missing required GRN fields as insufficient evidence.

### Feature 5: Business Impact Analysis

Calculate:
- Ordered quantity.
- Received quantity.
- Missing quantity.
- Invoice quantity.
- Production requirement.
- Potential shortage.

Do not invent financial losses or delivery commitments.

### GRN Validity and Aggregation (MVP Business Rules)

A valid GRN must have a unique GRN ID, Purchase Order ID,
product/line-item ID, positive received quantity, receipt date, and an
accepted/posted status. Multiple valid GRNs may be accumulated.
Duplicate GRNs must not be counted twice. Cancelled, reversed and
rejected GRNs contribute no received quantity. A corrected GRN
supersedes the original rather than adding another receipt. Conflicting
GRNs must be flagged for manual review. Missing required fields mean
evidence is insufficient. Complex ERP-specific GRN handling is outside
the first MVP.

### Feature 6: Resolution Planning

Generate recommended actions based on:
- Incident type.
- Available evidence.
- Business rules.
- Operational impact.

Every recommendation must explain why it is proposed.

### Feature 7: Human Approval and Invoice Review

Invoice review states are `PENDING_REVIEW` (initial), `UNDER_REVIEW`,
`APPROVED`, and `REJECTED`. An authorized finance user may move an
invoice from `PENDING_REVIEW` to `UNDER_REVIEW`; only an authorized
finance user may approve or reject it. AI must never change invoice
approval status. Record decisions and prevent unauthorized execution.
The primary demo leaves invoice review `PENDING_REVIEW`.

### Feature 8: Follow-up Coordination

For the demo:
- Generate supplier clarification messages.
- Create internal follow-up tasks.
- Record simulated supplier responses.
- Update incident status.

Clearly identify simulated external actions.

### Feature 9: Resolution Verification

- Process updated business records.
- Recalculate the original discrepancy.
- Check whether resolution conditions are satisfied.
- Close delivery incidents only when sufficient valid GRN evidence
  confirms the ordered quantity was received.
- Keep delivery resolution independent from invoice review; show linked
  open issues in the overall business case.

### Feature 10: Audit Timeline

Record:
- Incident detection.
- Evidence collected.
- Investigation findings.
- Recommendations.
- Approval decisions.
- Follow-up activities.
- Updated records.
- Verification results.
- Closure decision.

## 4. Primary Demo Scenario

Business:
Apex Manufacturing.

Supplier:
Global Industrial Supplies.

Initial simulated records:

- Purchase order: 1,000 units.
- Supplier delivery confirmation: 1,000 units.
- First goods receipt: 700 units.
- Supplier invoice: 1,000 units.
- Production requirement: 900 units.

Expected workflow:

1. ResolveAI detects a 300-unit discrepancy.
2. It investigates the supporting records.
3. It identifies a conditional 200-unit production shortage beyond the
   currently received quantity, assuming zero additional usable inventory
   and no other inbound supply. If those inputs are missing, impact is
   unknown.
4. It flags the invoice for finance review, which remains
   `PENDING_REVIEW` in the primary demo.
5. It prepares a supplier clarification message.
6. A simulated supplier response confirms that 300 units
   will be delivered.
7. A simulated second goods receipt records 300 units.
8. ResolveAI verifies that total received quantity is 1,000.
9. The delivery discrepancy is verified and marked resolved using the
   accumulated valid GRNs.
10. Invoice review remains `PENDING_REVIEW`; finance approval is not part
    of the demo. The overall case shows the linked invoice issue remains
    open.

## 5. Out of Scope

The first release will not include:

- Full ERP implementation.
- Real payment execution.
- Autonomous financial approval.
- Multiple real ERP integrations.
- Complex supplier portals.
- Mobile applications.
- Multi-tenant SaaS billing.
- Advanced forecasting.
- Universal business automation.
- Large-scale distributed infrastructure.

### Production Impact Rule for the Primary Demo

The demo assumes zero additional usable inventory and no other inbound
supply. The 200-unit shortage (900 required minus 700 received) is
conditional on those assumptions. If inventory or inbound-supply
information is missing, show impact as unknown rather than inventing a
shortage.

## 6. AI Responsibilities

AI may:
- Analyze available evidence.
- Explain findings and uncertainty.
- Recommend next steps.

Deterministic application logic must handle:
- Quantity calculations.
- Duplicate checks.
- Business rule enforcement.
- Permission checks.
- Approval state transitions.
- Resolution verification conditions.

AI cannot perform actions that require human authorization, bypass
role-based permissions, or make approval decisions. AI cannot approve or
reject invoices or change invoice approval status.

## 7. Success Criteria

The first live demo is accepted when the following mandatory scenarios
pass:

- One complete partial-delivery incident lifecycle can be demonstrated.
- A complete-delivery scenario can be demonstrated.
- The 300-unit discrepancy is detected correctly from valid GRN evidence;
  supplier confirmation and dispatch evidence are not counted as receipt.
- Duplicate, cancelled, reversed and rejected GRNs do not increase
  received quantity; corrected records supersede originals; conflicting
  GRNs are flagged; missing required fields yield insufficient evidence.
- Evidence can be traced to its source records.
- The conditional 200-unit shortage is shown only under the stated demo
  assumptions; missing inventory information yields unknown impact.
- Sensitive actions require authorization.
- Simulated follow-ups update the incident.
- The final 1,000-unit receipt is verified correctly from accumulated
  valid GRNs.
- Invoice review stays `PENDING_REVIEW` throughout the primary demo and
  the overall case shows the linked open invoice issue.
- The incident timeline records the complete lifecycle.
- The application can be run reliably for a live demonstration.

Actual test results must be recorded after execution.

Duplicate-invoice and delayed-delivery scenarios are future extensions
and are not acceptance requirements for the first live demo.

## 8. Implementation Priority

Priority 1:
- Core data model.
- Business record ingestion.
- Incident detection.
- Evidence correlation.
- Incident dashboard.

Priority 2:
- Investigation explanation.
- Business impact.
- Resolution recommendations.
- Approval workflow.

Priority 3:
- Follow-up simulation.
- Resolution verification.
- Audit timeline.
- Demo polish.

## 9. MVP Constraints

- Keep the architecture lightweight.
- Prefer deterministic logic for critical calculations.
- Use AI only where it adds meaningful value.
- Avoid unnecessary infrastructure.
- Clearly label simulated records and integrations.
- Preserve existing working frontend functionality.

## 10. Current Status

Scope: Proposed.

Architecture: Not finalized.

Implementation: Not started.

Customer validation: Pending.

Technical validation: Planned.
