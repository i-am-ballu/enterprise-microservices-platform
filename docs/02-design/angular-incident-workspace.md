# Phase 7.17 — Incident dashboard and investigation workspace

## Routes and ownership

The client-rendered workspace lazy-loads /incidents and /incidents/:id inside the
[authenticated shell](angular-authentication.md). Only Procurement Executives see
the links and pass the role guard. Spring Boot checks current membership and
creator ownership on every request. No owner ID comes from Angular. The client
uses the configured API origin and existing bearer interceptor. Expiry or a
matching session's 401 returns the user to login with a session-ended notice.
A 403 retains the session. A 404 does not distinguish foreign and missing records.

## Reads and presentation

The [incident contract](incident-read-api.md) defines the seven GETs. The list
retains server order, requests 20 rows and keeps the zero-based page in the URL.
The detail read validates identity before requesting evidence, discrepancy,
impact, investigation and audit in parallel. Each response has its own snapshot.
The page waits for all panels, checks scope and evidence count, and discards
failed or inconsistent loads. Refresh and route changes replace outstanding
requests. No automatic retry or persistent client cache is introduced.

IDs and quantities stay strings. Null is unknown. The original incident and
current delivery position are separate. Supplier claims, eligible receipts and
inventory observations have distinct labels. Operational status comes from the
server. Conditional shortage and assumptions have a separate simulation panel.
The browser performs no business arithmetic. Explanations use text interpolation.
UTC instants remain in wire format. The layout wraps long values and stacks
panels on narrow screens.

## Verification

Run ng build and ng test --watch=false from frontend/angular-app using the
installed Angular CLI. Router tests use Angular's HTTP testing backend and
synthetic responses. They do not prove live authorization or fixture coverage.

Checkpoint B requires browser checks at desktop and narrow widths, keyboard
navigation, login and expiry, role restrictions, list empty state and HTTP error
handling. With authorized data, compare page navigation, detail panels,
precision and source references against the API and verify foreign denial.
Keep INC-17 through INC-22 deferred until a genuine owned incident exists.
INC-23 requires a genuine foreign incident. Never seed development from the UI.
