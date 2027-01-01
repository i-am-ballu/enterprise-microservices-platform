# Phase 7.17 — Angular incident dashboard and investigation workspace

Checkpoint B and the operator's visual review passed for the available development
data. Publication and formal closure require independent remote verification.
See the [workspace design](angular-incident-workspace.md)
and [API contract](incident-read-api.md).

## Scope

The Angular client reads the creator-scoped incident list and six detail resources.
The existing session interceptor and route guards control navigation. Spring Boot
continues to enforce active Procurement Executive membership and case ownership.
A successful list request grants no access to other creators' resources.
The UI keeps string IDs and decimal quantities intact. It separates historical
incident information, current receipts, unknown operational impact and conditional
shortage assumptions. Separate requests can reflect different snapshots.
There are no changes to the backend, V1–V14, application dependencies or privileges.

## Automated inventory

| Suite | Passed |
|---|---:|
| Backend standard, database-independent | 744 |
| Backend standard, database-backed | 437 |
| Backend integrity diagnostics | 5 |
| Historical physical cases | 30 |
| Angular tests across three files | 31 |
| Combined distinct cases | 1,247 |

The [Phase 7.16 inventory](phase-7-16-acceptance.md) accounts for the first
1,216 cases. The Angular production build passed and all 21 existing and 10 new
Angular cases passed. Mock HTTP checks cover detail rendering, precision, role
denial, invalid input, request failures and scope mismatch. Browser checks,
launcher controls and repeated executions are excluded from the automated total.

## Browser acceptance

Five private manifests and their listed records were verified. Acceptance combines
completed assertions from distinct runs. Interrupted runs retain their stop markers.

- Anonymous navigation redirected to sign-in. Cross-origin listing returned 401.
  Login and the Procurement list showed no horizontal document overflow at
  1440, 768 and 390 pixels. The mobile navigation opened and closed.
- Procurement completed four authenticated HTTP 200 listing GETs for initial
  display, refresh, page two and return. Two OPTIONS requests were counted
  separately. The empty state matched the responses. Invalid page input was
  rejected. Dashboard return and logout passed.
- Warehouse and Finance each completed login and current-user reads with HTTP
  200. The expected identity, role label, hidden incident navigation and route
  denial were verified. Warehouse signed out successfully.
- Finance client expiry under accelerated Chrome time showed the session-ended
  notice, cleared login form and stable signed-out route. Before login, during
  the session and after expiry, checks found no local or session storage entries,
  script-visible cookies, IndexedDB databases or Cache Storage caches. The final
  run verified authentication request counts, no incident reads, listener
  preservation, zero reported runtime errors or uncancelled transport failures,
  and isolated profile removal. These observations do not establish server-side
  token expiry or the absence of HTTP-only cookies.

## Verification tooling and limits

Early launcher issues included counting preflights as possible GETs and treating
CDP replies as events. The original Warehouse stop lacked authentication details.
A focused run verified both restricted roles. A stale step label then obscured
an asynchronous storage check. A subsequent run isolated an IndexedDB timeout.
Chrome reproduced the timeout on a synthetic page after its virtual clock froze.
The final run retained the expired application tab and inspected shared IndexedDB
and Cache Storage metadata from a normal-clock static SVG tab with the same
browser context and storage key. Tab-local checks remained on the application tab.

Phase 7.16 retains 30 operator-attested HTTP passes and seven manual deferrals.
INC-17 through INC-22 require a genuine owned incident. INC-23 requires a genuine
foreign incident. Populated pagination, live detail navigation, evidence,
discrepancy, impact, investigation and audit rendering remain unverified.
No fixture was created for browser acceptance.

## Manual visual acceptance

The operator attested that all seven visual checks passed. These observations
are separate from the automated inventory and the earlier manual HTTP cases.

| Case | Observation | Result |
|---|---|---|
| VIS-01 | Desktop dashboard spacing, identity and navigation | PASS |
| VIS-02 | Incident heading, empty state and pagination | PASS |
| VIS-03 | Refresh without stale content or layout disruption | PASS |
| VIS-04 | Tablet layout and collapsed navigation | PASS |
| VIS-05 | Mobile layout without clipping, overlap or horizontal scrolling | PASS |
| VIS-06 | Keyboard navigation and visible focus | PASS |
| VIS-07 | Sign-out followed by browser Back kept protected content inaccessible | PASS |
