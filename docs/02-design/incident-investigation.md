# Phase 7.15 — Evidence-based incident investigation

Incident Management exposes an internal synchronous Java operation,
`IncidentInvestigationService.investigate(incidentId)`. Its only input is an incident ID.
It calls [incident impact](business-impact-analysis.md) once inside a read-only REQUIRED
repeatable-read transaction. The existing service checks trusted authentication,
active Procurement Executive membership, case creator, actual transaction activity,
JDBC isolation and autocommit. It verifies the open single-incident case, creation
audit and evidence membership before returning current observations. Access and
persistence failures propagate. Revocations after the consistent read snapshot may
only become visible on a subsequent request. This view cannot authorize a write.

## Findings

Investigation projects the validated result without querying repositories or
recalculating receipt quantities, eligibility, outstanding quantities or impact.
It carries the source evaluation instant, simulation context and operational status.
Findings use stable codes, controlled explanations, typed local record references,
optional exact decimal quantities with units and sorted reason or assumption codes.
No free-form source narrative, user credential or raw document is needed.

* The original audited incident and its evidence IDs survive a changed current
  position. References identify records, not historical copies of their values.
* A recorded supplier claim or invoice establishes what was stated or billed.
  Only eligible receipt contributors support a current received quantity.
  A supported partial delivery is distinct from an unclassified outstanding balance.
* Conflicting histories, ambiguous balances, review requirements and absent
  observations remain explicit. Missing receipt quantity cannot become zero.
  Operational coverage remains unknown or requires review under V14.
* With 1,000 ordered and claimed, 700 received and 1,000 invoiced, the current
  gap is 300. With independently observed stock of 700 and demand of 900, the
  separate simulation can illustrate 200 missing under its three assumptions.
  The 24-hour observation rule is simulation-only. No receipts are added to stock.
* After the remaining 300 arrive, a zero gap does not close the incident or
  establish production coverage. A subsequent independent balance may support
  conditional coverage. No finding assigns fault or asserts a proven root cause.

The view is transient. No investigation record, audit write, new role, external
provider, REST endpoint or UI is introduced. Future display must enforce visibility
and minimize exposed references. Any external analysis requires a separate data,
authorization, traceability and retention decision.

## Verification

Use offline projection tests and guarded rollback-only integration tests in both
Asia/Kolkata and UTC. The impact and investigation tests share audited fixture
construction and the same database guard. The fixture writes are test setup.
The projection cannot persist changes. Check transaction participation, creator
restrictions, original evidence continuity, unchanged incident and audit state,
conflicting observations and post-test cleanup. Count targeted runs only once
through the standard suite.
