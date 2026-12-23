# ResolveAI — Target Users

## 1. Target Market

Initial target market:

Small manufacturing businesses.

The initial product workflow focuses on procurement incident
resolution and cross-functional operational outcomes.

This market definition is an initial hypothesis and requires validation.

## 2. Primary User

### Procurement Executive

Responsibilities:
- Create and manage purchase orders.
- Coordinate with suppliers.
- Track supplier delivery commitments.
- Review procurement discrepancies.
- Coordinate with warehouse and finance teams.

Potential challenges to investigate:
- Comparing purchase orders with supplier confirmations.
- Tracking partial or delayed deliveries.
- Following up on unresolved supplier issues.
- Understanding the status of procurement incidents.

Main user need:

The procurement executive needs a clear way to identify,
investigate and coordinate the resolution of procurement incidents.

## 3. Supporting Users

### Accounts and Finance Executive (Supporting Role)

Responsibilities:
- Review supplier invoices.
- Compare invoices with purchase and receipt records.
- Identify unsupported invoice quantities.
- Prepare invoices for authorized approval.

Main user need:

Review invoice evidence. Only an authorized finance user may move an
invoice to `UNDER_REVIEW`, approve it or reject it. AI never changes
invoice approval status.

### Warehouse and Inventory Manager (Supporting Role)

Responsibilities:
- Record incoming goods.
- Verify delivered quantities.
- Maintain goods receipt records.
- Report shortages or damaged goods.

Main user need:

Maintain accurate GRNs and communicate delivery discrepancies. Valid
GRNs prove warehouse receipt; supplier confirmations and dispatch
evidence do not.

### Operations Manager

Responsibilities:
- Monitor production requirements.
- Understand inventory shortages.
- Coordinate operational priorities.
- Manage business-impacting incidents.

Main user need:

Understand which unresolved incidents may affect production
and what actions should be prioritized.

### Business Owner or Finance Manager

Responsibilities:
- Review important business risks.
- Approve sensitive financial or supplier-related actions.
- Monitor unresolved operational incidents.

Main user need:

Get a clear explanation of important incidents and retain
control over sensitive business decisions.

## 4. User Roles in the MVP

| Role | Main responsibility |
|---|---|
| Procurement Executive | Primary incident user |
| Accounts Executive | Supporting role: invoice review and authorized decisions |
| Warehouse Manager | Supporting role: GRN recording and receipt evidence |
| Operations Manager | Business impact and priorities |
| Authorized Approver | Approve sensitive actions |

## 5. Primary User Journey

1. Procurement executive opens the ResolveAI dashboard.
2. ResolveAI identifies a potential delivery discrepancy.
3. The executive reviews the incident evidence.
4. ResolveAI explains the possible root cause and business impact.
5. ResolveAI proposes a resolution plan.
6. The appropriate person reviews and approves sensitive actions.
7. Relevant updates are recorded.
8. ResolveAI verifies delivery using sufficient valid GRNs.
9. Invoice review remains separately visible; the overall case shows
   linked issues that remain open.

## 6. User Validation Status

These user roles are initial product hypotheses.

No customer interviews or user feedback have been completed yet.

Actual responsibilities, workflow frequency, pain points and
product expectations must be validated through research.

## 7. Open Questions

- Do small businesses have a dedicated procurement executive?
- Who normally verifies goods receipt quantities?
- Who is responsible for invoice matching?
- How are supplier follow-ups currently managed?
- Who is authorized to move an invoice to UNDER_REVIEW or approve/reject it?
- How are conflicting or corrected GRNs reviewed in current workflows?
- What evidence do users consider sufficient to verify delivery?
- Which existing business software is used?
- Would users prefer a dashboard, email notifications or both?
