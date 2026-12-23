# ResolveAI — Problem Statement

## 1. Product Context

ResolveAI is an Autonomous Business Resolution Platform.

The initial target market is small manufacturing businesses. The first product workflow focuses on procurement and
supply-chain incident resolution.

## 2. Problem Statement

Small manufacturing businesses often manage
procurement activities using information spread across purchase orders,
supplier confirmations, goods receipt records, invoices, inventory
records, emails and spreadsheets.

When these records contain conflicting information, employees may need
to manually collect and compare records, identify the reason for the
discrepancy, contact suppliers, coordinate with internal teams and
follow up until the issue is resolved.

This can make it difficult to identify problems early, understand their
business impact and ensure that corrective actions are completed.

ResolveAI is an evidence-based, cross-functional business incident
resolution platform. Its value is connecting procurement discrepancies
to operational impact, coordinating approved actions and verifying
outcomes. It is not positioned as another invoice-matching tool.

## 3. Example Business Problem

Consider the following simulated procurement scenario:

- Purchase order: 1,000 units.
- Supplier delivery confirmation: 1,000 units.
- First warehouse goods receipt: 700 units.
- Supplier invoice: 1,000 units.
- Production requirement: 900 units.

The records do not agree.

The business needs to understand:

1. Why does the supplier claim 1,000 units were delivered?
2. Why does the warehouse record only 700 units?
3. Is the invoice supported by available receipt evidence?
4. Is the production schedule at risk? The initial demo assumes zero
   additional usable inventory and no other inbound supply, so the
   200-unit shortage is conditional on those assumptions. If inventory
   information is missing, the impact is unknown.
5. What action should be taken?
6. Has the delivery issue been resolved, and are linked issues such as
   invoice review still open?

This scenario is a product demonstration hypothesis, not a verified
customer incident.

## 4. Target Problem Area

The broader business problem area for small manufacturing businesses
includes:

- Differences between purchase orders and supplier confirmations.
- Differences between supplier invoices and goods receipt records.
- Missing or delayed deliveries. Delayed delivery is part of the broader
  problem context, but is a future extension and is not a mandatory
  first-demo feature. The first demo focuses on a supplier delivery
  quantity discrepancy and its resolution through evidence-based
  investigation.
- Potential payment approval risks caused by unresolved discrepancies.
- Production or inventory risks caused by supply shortages.
- Lack of visibility into pending incidents and follow-ups.
- Difficulty confirming whether a corrective action resolved the issue.

## 5. Why Existing Manual Workflows May Be Difficult

Potential difficulties to investigate include:

- Business information is distributed across different records.
- Employees manually compare documents.
- The reason behind a discrepancy may not be immediately clear.
- Follow-ups may depend on emails or individual employees.
- Business impact may not be visible from a single document.
- Resolution status may not be tracked consistently.

These points are research hypotheses. They must not be presented as
verified facts until supported by research or user feedback.

## 6. Proposed Product Outcome

ResolveAI aims to provide a closed-loop incident resolution workflow:

1. Detect a potential business incident.
2. Collect and correlate relevant evidence while preserving what each
   record can and cannot prove.
3. Investigate the possible root cause.
4. Explain the business impact and uncertainty.
5. Recommend an actionable resolution plan.
6. Request human approval for sensitive actions.
7. Coordinate permitted actions and follow-ups.
8. Verify updated records and resolve delivery separately from invoice
   review.
9. Show linked open issues in the overall business case.
10. Maintain a complete incident audit history.

## 7. Initial Target Users

- Purchase and procurement executives.
- Accounts and finance executives.
- Warehouse and inventory managers.
- Operations managers.
- Business owners and authorized approvers.

The initial user profiles are hypotheses that require validation.

## 8. Product Boundaries

Evidence rules for the MVP:
- A Purchase Order proves what was ordered.
- Supplier confirmation proves what the supplier stated or committed.
- Dispatch evidence supports shipment claims.
- A valid Goods Receipt Note (GRN) proves what the warehouse recorded
  as received. Supplier confirmation and dispatch evidence never count
  as warehouse receipt.
- An invoice records what the supplier requests payment for.
- Updated valid GRNs support delivery resolution.
- Multiple valid GRNs may be accumulated. Duplicate GRNs are not counted
  twice; cancelled, reversed and rejected GRNs contribute no quantity.
- Corrected GRNs supersede the original record. Conflicting GRNs are
  flagged for manual review. Missing required fields mean evidence is
  insufficient.
- A valid MVP GRN has a unique GRN ID, Purchase Order ID,
  product/line-item ID, positive received quantity, receipt date and
  accepted/posted status. Complex ERP-specific GRN handling is out of
  scope.

Invoice review lifecycle: `PENDING_REVIEW` (initial), `UNDER_REVIEW`,
`APPROVED`, `REJECTED`. An authorized finance user may move an invoice
to `UNDER_REVIEW` and is the only user who may approve or reject it. AI
must never change invoice approval status. Delivery resolution does not
resolve invoice review.

ResolveAI will not independently:

- Execute supplier payments.
- Approve financial transactions without authorization.
- Make unauthorized commitments to suppliers.
- Treat unverified information as confirmed evidence.
- Close incidents without checking the available resolution evidence.
- Treat supplier confirmation or dispatch evidence as proof of receipt.
- Change invoice approval status with AI.

## 9. Assumptions and Unknowns

The following questions require further research:

- How frequently do these incidents occur in small businesses?
- How are purchase orders, goods receipts and invoices currently managed?
- Which tools or ERP systems are commonly used?
- How much manual effort is involved in investigating discrepancies?
- Who is responsible for approving corrective actions?
- Which incidents create the greatest operational impact?
- Would businesses trust an AI system to investigate and coordinate
  these workflows?
- What GRN corrections, conflicts and status variations occur in actual
  workflows, and who reviews them?
- How do businesses determine usable inventory and other inbound supply
  when assessing production impact?

## 10. Initial Success Definition

The first live demo should demonstrate one complete partial-delivery
incident lifecycle and a complete-delivery scenario. ResolveAI must:

- Detect a deliberately introduced discrepancy in test data.
- Identify the relevant supporting records.
- Explain the discrepancy accurately.
- Show the 200-unit production shortage only as conditional on zero
  additional usable inventory and no other inbound supply; show impact
  as unknown if required inventory information is missing.
- Generate a reasonable resolution plan.
- Enforce human approval for sensitive actions.
- Track simulated follow-up events.
- Verify delivery resolution using sufficient valid GRNs.
- Leave invoice review at `PENDING_REVIEW` in the primary demo.
- Show linked issues that remain open in the overall case.
- Preserve an auditable incident timeline.

Actual accuracy and performance must be measured through testing.
No performance results are assumed at this stage.

## 11. Validation Status

Status: Initial problem hypothesis documented; approved product decisions
are recorded above, while customer validation remains pending.

Customer interviews: Not yet completed.

Customer validation: Not yet established.

Technical validation: Pending.

Research evidence: To be documented separately.
