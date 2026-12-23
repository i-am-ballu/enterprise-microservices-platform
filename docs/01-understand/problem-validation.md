# ResolveAI — Problem Validation

## 1. Validation Objective

Evaluate whether procurement and supply-chain incident resolution
is a meaningful problem area for small manufacturing businesses.

This document separates public research, product assumptions,
customer validation and technical validation.

## 2. Public Research Evidence

### Finding 1: MSME Payment Delays

Source:
Government of India, Economic Survey 2025-26.

Evidence:
The Economic Survey discusses delayed MSME payments and estimates
approximately ₹8.1 lakh crore locked in delayed payments.

What this supports:
Payment delays and working-capital challenges are important
issues in the MSME ecosystem.

What this does not prove:
It does not establish how frequently supplier delivery
discrepancies occur or whether businesses need ResolveAI.

### Finding 2: Existing Invoice Matching Solutions

Sources:
- SAP Concur
- Zoho ERP
- Tipalti

Evidence:
Existing products provide purchase-order matching, receipt
matching, invoice validation and approval workflows.

What this supports:
Basic invoice matching is an established software capability.

Product implication:
ResolveAI is differentiated as an evidence-based, cross-functional
business incident resolution platform that connects procurement
discrepancies to operational impact, coordinates approved actions and
verifies outcomes. This positioning is a product decision, not proof of
customer demand or a validated market gap.

## 3. Product Assumptions

The following assumptions require customer validation:

1. Small businesses experience procurement discrepancies.
2. Employees spend meaningful time investigating these incidents.
3. Information is distributed across multiple business records.
4. Existing workflows may not provide sufficient resolution visibility.
5. Businesses may value evidence-based AI investigation.
6. Businesses may want automated follow-ups with human approval.
7. Verified resolution tracking may provide additional value.

Status: Not yet customer-validated.

## 4. Customer Validation

Initial target segment: Small manufacturing businesses.
Primary user: Procurement Executive. Warehouse and Accounts teams are
supporting roles. These choices are product decisions; customer
validation remains pending.

Interviews completed: 0.

Customer feedback: Not available.

Customer validation status: Pending.

No claims about customer demand, adoption or willingness to pay
should be made at this stage.

## 5. Technical Validation Plan

Use clearly labelled simulated procurement records.

Initial test scenarios:

### Mandatory Scenario 1: Partial-Delivery Lifecycle

- Ordered: 1,000 units.
- Supplier confirmation: 1,000 units.
- First goods receipt: 700 units.
- Invoice: 1,000 units.

Expected result:
ResolveAI identifies a 300-unit discrepancy from valid GRN evidence,
shows traceable evidence, coordinates simulated follow-up and verifies
an additional 300-unit valid GRN for total receipt of 1,000. Delivery is
resolved while invoice review remains PENDING_REVIEW and visible as an
open linked issue. The demo assumes zero additional usable inventory and
no other inbound supply, so the 200-unit production shortage is
conditional; if inventory information is missing, impact is unknown.

GRN rules for this scenario: a valid GRN has a unique GRN ID, Purchase
Order ID, product/line-item ID, positive received quantity, receipt date
and accepted/posted status. Multiple valid GRNs may be accumulated.
Duplicates are not counted twice; cancelled, reversed and rejected
GRNs add no quantity. A corrected GRN supersedes its original. Conflicts
are flagged for manual review, and missing required fields mean evidence
is insufficient. Supplier confirmation and dispatch evidence never count
as warehouse receipt. Complex ERP-specific GRN handling is outside the
first MVP.

Invoice review starts at PENDING_REVIEW. An authorized finance user may
move it to UNDER_REVIEW and only an authorized finance user may approve
or reject it. AI must never change invoice approval status. Finance
approval is not required during the primary demo.

### Mandatory Scenario 2: Complete Delivery

- Ordered: 1,000 units.
- Valid GRN evidence records 1,000 units received.
- Invoice: 1,000 units.

Expected result:
ResolveAI identifies no quantity discrepancy.

### Future Extension: Duplicate Invoice

- Purchase order: PO-1001.
- First invoice: INV-2001.
- Second invoice: INV-2001.

Expected result:
ResolveAI flags a potential duplicate invoice for review.

### Future Extension: Delayed Delivery

- Supplier committed delivery date: Day 5.
- Current simulated date: Day 7.
- Goods receipt: Not recorded.

Expected result:
ResolveAI identifies a potentially overdue delivery and
checks available evidence before concluding that goods
were not delivered.

### Covered by Mandatory Scenario 1: Resolution Verification

- Original receipt: 700 units.
- Additional receipt: 300 units.
- Total received: 1,000 units.

Expected result:
ResolveAI verifies the quantity discrepancy is resolved.

These are planned technical tests, not completed test results. The
partial-delivery lifecycle and complete-delivery scenario are mandatory
for the first live demo. Duplicate-invoice and delayed-delivery
scenarios are future extensions and are not first-demo acceptance
requirements.

## 6. Validation Metrics

Measure the following during technical testing:

- Incident detection accuracy.
- Evidence correlation accuracy.
- Quantity discrepancy calculation accuracy.
- Duplicate invoice detection accuracy (future extension).
- Business impact calculation correctness.
- Resolution recommendation quality.
- Approval enforcement.
- Resolution verification accuracy.
- Audit history completeness.

Record actual results after tests are implemented and executed.

## 7. Risks and Limitations

- Simulated records do not prove real customer demand.
- AI-generated explanations may be incorrect.
- Missing documents can create uncertainty.
- Supplier confirmation and dispatch evidence are never proof of
  warehouse receipt; valid GRNs are the receipt evidence.
- Financial actions require appropriate authorization.
- Existing ERP products may already solve parts of this workflow.

## 8. Current Conclusion

Public research supports the importance of MSME payment challenges
and confirms that invoice matching is an established software capability.

The opportunity for ResolveAI is to investigate a broader,
evidence-based and closed-loop business incident resolution workflow.

The product opportunity remains a hypothesis until validated
through customer research and competitive analysis.

Overall status:
- Desk research: Preliminary.
- Customer validation: Pending.
- Technical validation: Planned; no technical tests are reported as
  completed.
