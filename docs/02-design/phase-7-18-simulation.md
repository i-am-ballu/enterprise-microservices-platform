# Phase 7.18 — Controlled delivery simulation

## Purpose

Exercise the [incident API](incident-read-api.md) and [Angular workspace](angular-incident-workspace.md)
with genuine, privately isolated simulated records. This is an opt-in development
acceptance harness. It adds no production endpoint, application profile or migration.

## Isolation and identity

The macOS launcher in tools/scenario718.py needs Java 21, the populated offline
Maven cache, Oracle MySQL 26.7.0, Node, installed Angular tooling, Chrome and
an interactive terminal. Use python3 -I after source review. Never point this
harness at an existing schema. Every invocation uses a new private directory,
server UUID, socket, data files, accounts, signing key and one-use marker.
All three listeners use 127.0.0.1 exclusively.

| Port | Purpose |
|---|---|
| 13318 | Disposable MySQL, resolveai718 only |
| 18080 | Spring Boot from the opt-in IsolatedScenarioIT |
| 4218 | Private copy of the Angular production build with isolated API origin |

The service runs with the same creator filtering and real password and JWT flow.
The browser receives no database credentials. The private socket administrator
bootstraps accounts, verifies state and shuts down this server. The migrator has
schema-scoped SELECT, CREATE, ALTER, INDEX, REFERENCES and INSERT, with UPDATE confined to flyway_schema_history for
Flyway through V14. After migration its account is locked. The fixture runtime
has schema SELECT and table INSERT on the 17 simulation input and creation tables.
The first run stopped at the GRN exclusive read. The fresh disposable runtime
also requires actual table-level UPDATE on goods_receipt_note, purchase_order
and delivery_incident for SELECT FOR UPDATE. These rights permit row changes.
No schema-wide UPDATE, DELETE, administrative privileges or GRANT OPTION are
granted. Before releasing the fixture gate the launcher compares the complete
runtime grants and exercises three exclusive and seven shared locking reads in
a rolled-back runtime transaction. Empty-table probes establish permissions,
not contention. Never restart or reuse the failed data directory.
It has no DDL rights or writes to role, history or warehouse reviews. This fixture
account can insert source data and is not a production privilege template.

The explicit IT checks the URL, empty schema, connection account, UUID, private
data directory, FK enforcement and port before Flyway. Spring startup disables
further migration and SQL initialization and validates Hibernate mappings.

## Two independently owned cases

Both sim.owner and sim.other are synthetic Procurement Executives with separate
products, orders, warehouse recorders and passwords. Only use newly chosen
disposable passwords. JPA persists users, assignments and source fixtures through
existing entity contracts. This simulates ingestion, not a real ERP connection.
The credential service authenticates each initiator. The production incident
command owns each creation transaction, including the case, evidence and audit.
A replay must return the same identifiers. Fixture setup and the later receipt
are separate commits. A failed run is never repaired in place.

| Observation | Initial | After the second receipt for sim.owner |
|---|---|---|
| Order, supplier claim, invoice | 1,000 EA each | Unchanged |
| Eligible receipts | 700 EA | 1,000 EA |
| Current outstanding quantity | 300 EA | 0 EA |
| Independent stock observation | 700 EA | Predates latest receipt |
| Production requirement | 900 EA | Unchanged |
| Operational impact | UNKNOWN | UNKNOWN |
| Simulated shortage | 200 EA conditional | Withheld pending fresh inventory |
| Historical incident | OPEN | Same OPEN incident |

The initial projection assumes usable stock remains valid, no other usable
inbound supply by the deadline and no competing allocation. Never add the GRN
to stock again. A new receipt supplies no independent inventory measurement.
The other owner's incident remains partial. No automatic resolution occurs.

## Operator sequence

1. Run the reviewed launcher. Enter two distinct disposable passwords (12–20
   printable ASCII characters without spaces). Type SIMULATE_718 only to start
   this isolated exercise. No shared database credentials are needed.
2. Wait for INITIAL_ANGULAR_OK and INITIAL_HTTP_OK. Inspect the displayed URL
   and incident IDs. Use a private browser window at http://127.0.0.1:4218/login.
   Sign in as sim.owner. Open the only incident. Inspect the simulation label,
   all six resources, three audit events, five historical references and
   conditional impact. Do not use the development frontend or API.
3. Import only the generated isolated.postman_collection.json into a local
   Postman workspace. Check that every request uses port 18080 and that
   incidentId and foreignIncidentId match the printed IDs. Disable redirects.
   Use local Vault credentials for POST http://127.0.0.1:18080/api/auth/login
   with JSON username sim.owner and password from Vault. Store the returned
   accessToken only in the local Vault entry sim718-owner-token. Do not share,
   export or log credentials, tokens or raw responses. Clear the temporary
   entries after verification. Never use development tokens.
4. Within 15 minutes verify each row below and record actual status and
   assertion outcome independently. An automated check cannot attest a manual run.
5. Type RECEIVE_300 once to append one additional accepted GRN. After
   UPDATED_ANGULAR_OK and SECOND_RECEIPT_OK refresh the original detail.
   Confirm the table above, unchanged creation evidence and unchanged timeline.
   Inspect sim.other separately if desired. Within 15 minutes type FINISH.
6. Require the one-case Surefire result, postflight and SCENARIO_718_COMPLETE
   MANUAL_RESULTS_SEPARATE. Retain the private checks.txt and checks.sha256.
   Inspect the manifest verification output. Treat all other temporary files,
   including storage, logs and administrator configuration, as private. The
   stopped directory remains for separate retirement. Never publish it.

| Deferred case | GET under /api/incidents | Required response |
|---|---|---|
| INC-17 | /{owned} | 200, same simulated OPEN identity and five references |
| INC-18 | /{owned}/evidence | 200, five distinct simulated references |
| INC-19 | /{owned}/discrepancy | 200, 1,000 claimed, 700 received, 300 outstanding |
| INC-20 | /{owned}/impact | 200, UNKNOWN and conditional 200 with assumptions |
| INC-21 | /{owned}/investigation | 200, recorded incident and partial delivery findings |
| INC-22 | /{owned}/audit | 200, case creation, incident creation and evidence correlation |
| INC-23 | /{foreign}/audit | 404 INCIDENT_NOT_FOUND using the owner's token |

## Acceptance boundary

The launcher compares both owners' reads, denies cross-owner detail requests,
checks browser rendering before and after receipt, reconciles all 20 table
counts, 32 physical FK relationships, 100 enforced checks and two distinct
audit correlations. The one opt-in
IT is excluded from standard regression. Stop on any discrepancy and preserve
the private evidence. The launcher attempts cleanup of its own child processes
only. Never kill shared services, repair a schema or reuse partial fixtures.

## Phase 7.18 acceptance record

The first attempt failed when the disposable account lacked permission for
the exclusive receipt read. The failed reports and original manifest were
preserved. A fresh disposable server used the corrected grants and the ten
checksum-verified Angular assets. No production source or migration changed.

The recovery passed one isolatedLifecycle invocation with Maven exit zero,
zero failures, errors or skips. The sealed checks record and the separate
Surefire report agree. The launcher exercised both creator identities, replay
of each creation, all six owned resources and foreign-resource rejection
(404 INCIDENT_NOT_FOUND). Each case retained five simulated evidence references
and three successful creation events under one correlation per case.

| Measurement | Initial owner | Owner after second receipt |
|---|---:|---:|
| Ordered, claimed and invoiced (each) | 1,000 | 1,000 |
| Eligible received | 700 | 1,000 |
| Outstanding delivery quantity | 300 | 0 |
| Production requirement | 900 | 900 |
| Independent inventory observation | 700 | 700, stale |
| Conditional shortage | 200 under three assumptions | Withheld |
| Operational impact | UNKNOWN | UNKNOWN |

The second receipt removed the current discrepancy. It did not resolve the
OPEN incident or change its creation evidence or audit timeline. The other
owner retained the original partial delivery. A new inventory observation is
required before recomputing the simulation. Receipt quantities cannot be
added again to inclusive inventory.

Recorded postflight covered all 20 table counts, 32 foreign keys with zero
orphans, 100 enforced checks and six successful audit events. The disposable
server shut down and all three isolated listeners were released. Verification
used preserved evidence without restarting either disposable environment.

The cumulative automated inventory is 1,251 distinct cases. It comprises
1,216 previously accepted backend cases, 31 Angular cases, three scenario
guard cases and one successful physical lifecycle. The failed attempt and
individual HTTP and browser assertions add no separate automated cases.

### Operator verification

The operator personally verified the populated dashboard and all six incident
resources in the isolated simulation. The initial view showed 700 received,
a 300-unit delivery discrepancy and a conditional 200-unit production shortage.
After the second receipt, the refreshed view showed 1,000 received, zero
discrepancy, preserved OPEN incident history and stale inventory.

The operator confirmed HTTP 200 and every required response assertion for
INC-17 through INC-22 in Postman. INC-23 returned HTTP 404 with
INCIDENT_NOT_FOUND for the foreign incident. This closes the seven manual
deferrals from Phase 7.16 in the isolated environment. No manual checks failed
or were skipped. These operator-attested results are separate from the 1,251
automated cases.
