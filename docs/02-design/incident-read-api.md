# Phase 7.16 — Incident read API

Use the [Postman collection](../postman/incident-reads.postman_collection.json)
against an approved environment running this version. Checkpoint A does not deploy it.

## Access and scope

Every route below uses GET, JSON and the existing Authorization Bearer header.
Existing account resolution checks the signed JWT and reloads current roles.
The service checks the active Procurement Executive role in the repeatable-read
snapshot and restricts SQL to the authenticated Business Case creator. Warehouse
and finance roles alone have no access. No caller-supplied owner or role is accepted.

The list contains open, line-specific partial deliveries on open single-incident
cases. Overlapping PO-wide and repeated line scopes are excluded. Summaries are
record metadata only. Detail and child reads also require the existing audited
creation, evidence and impact checks. Invalid provenance fails closed. Each
request has its own snapshot. Results from multiple requests may differ after
an update. A read grants no authority to act.

## Angular contract

IDs and decimal quantities are strings. Preserve precision and use decimal-aware
formatting. Times are UTC instants. Codes are uppercase strings. Unknown quantities
are null, never inferred zero. Render explanations as plain text. Use the
simulation flag to label the source context and keep conditional output distinct
from operational conclusions.

All paths are relative to `/api/incidents`. An ID is a positive canonical decimal
integer through 9223372036854775807. Query parameters are allowed only on the list.

| Path | HTTP 200 response |
|---|---|
| Base path | `{page,size,hasNext,items:Summary[]}` |
| `/{id}` | `{incident:Summary,context,evidenceCount}` |
| `/{id}/evidence` | `{context,items:[{evidenceId,sourceType,sourceId,role,observedAt,validity,simulated}]}` |
| `/{id}/discrepancy` | `{context,ordered,claimed,received,outstanding,excess,position,comparison,claimMinusReceived,commitmentTiming,findings,partialDelivery,receiptReasons,claimIssues}` |
| `/{id}/impact` | `{context,operationalStatus,reasons,invoiceQuantity,balances,requirements,simulation}` |
| `/{id}/investigation` | `{incidentId,simulated,evaluatedAt,operationalStatus,findings,recommendations}` |
| `/{id}/audit` | `{context,items:[{eventId,occurredAt,action,outcome}]}` |

Summary includes incidentId, caseId, orderId, lineId, type, status, priority,
detectedAt and simulated. Context includes incidentId, orderId, lineId, productId,
unit, simulated and evaluatedAt. The list defaults to page 0 and size 20. Allowed
page range is 0–10000 and size is 1–100 with no leading zeros or duplicate keys.
Sort is detectedAt descending then incidentId descending. Pagination follows
authorization. An empty page returns 200 with an empty array. Offset pages can
shift during concurrent creation. Refresh from page zero after changes.

Evidence references are ordered by observation time then ID. They identify the
historical incident links. The discrepancy is the current line position. A zero
outstanding balance does not imply closure. A positive claimMinusReceived means
the supplier claimed more than eligible receipts. Missing or future records can
withhold comparisons. A commitment deadline is independent of a delivery claim.
No field assigns fault.

Balances carry value, unit and effectiveAt. Requirements carry value, unit and
dueAt for this line. Neither list is an instruction to sum competing observations.
Under V14, operationalStatus is UNKNOWN or REVIEW_REQUIRED. An optional simulation
contains status, available, potentialShortage and assumptions. Show its values
only with the assumptions and a conditional label. A 300-unit delivery discrepancy
and a conditional 200-unit shortage measure different things.

Investigation findings have kind, code, explanation, nullable value and unit,
references (type and id) and reasons. Only incident, case, verified evidence,
line and product reference types are exposed. References may be empty after
minimization. The audit timeline includes only case and incident subjects of
this case, ordered by time then event ID. Actor IDs, raw details, correlation
identifiers and free-form source labels are excluded.

## Errors and operations

| HTTP | JSON error | Meaning |
|---|---|---|
| 400 | INVALID_REQUEST | Invalid ID, unsupported, repeated or invalid query parameter |
| 401 | UNAUTHORIZED | Missing or invalid authentication |
| 403 | FORBIDDEN | Role or policy denial |
| 404 | INCIDENT_NOT_FOUND | Missing, unsupported or another creator's resource |
| 500 | INCIDENT_READ_FAILED | Internal failure or inconsistent required evidence |

The error envelope is `{"error":"CODE"}`. Transport and invalid CORS requests
can fail before MVC. Only configured Angular origins may preflight GET. Responses
are protected by Spring Security cache controls. Other paths and writes remain
denied. No migration, new grant, AI invocation or workflow mutation is required.

Use local secret storage for Postman. Supply the existing procurement bearer
and a different authenticated role through the named Vault entries. Use only
approved fixture IDs for owned and foreign examples. No fixtures are created
by the collection. An empty development list is valid. Defer positive detail
checks until authorized data exists. Never export responses containing private data.

### Phase 7.19 advisory resolution plan

The existing creator-only investigation GET returns an ordered array of
`recommendations`. Each item has a stable `action` code, plain-text `title`
and `rationale`, and a nonempty `basis` array of finding codes from this
response. A code may identify multiple observations. Recommendations include
no additional source identifiers. See [planning rules](resolution-planning.md).
