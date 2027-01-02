# Phase 7.19 — Recommendation and resolution planning

## Scope

The [resolution planner](resolution-planning.md) derives an advisory sequence
from the same authorized, repeatable-read snapshot used for the investigation.
Each step cites finding codes in that response. The Angular workspace validates
those links and presents the reasons without initiating actions. The existing
[investigation GET](incident-read-api.md) retains creator-only access and
foreign-resource redaction. Authorization applies to the transaction snapshot.

## Automated verification

| Scope | Passed | New unique cases |
|---|---:|---:|
| Java investigation and response projection | 25 | 6 |
| Angular incident workspace | 12 | 2 |
| Guarded incident API integration, UTC | 9 | 1 |
| Reused isolated lifecycle | 1 | 0 |

The accepted 1,251-case baseline plus nine additions gives **1,260 unique
automated cases**. These were focused checks. The entire historical inventory
was not rerun. The isolated test database retained V14, three permanent roles,
no transactional fixtures and zero orphans across 32 foreign keys.

## Populated simulation

The isolated browser and API checks exercised genuine simulated incidents
for two creators. Cross-owner requests returned 404. With 1,000 units ordered
and claimed and 700 received, the plan recommended supplier clarification,
coverage checks and independent Finance review. The delivery gap was 300.
Against demand of 900 and an independent balance of 700, the projected 200
shortage was conditional. Operational coverage remained UNKNOWN.

After the additional 300 units, the owner had 1,000 received and zero
outstanding. Delivery verification replaced supplier clarification. The
inventory observation predated the new receipt, so the plan requested a
fresh count and withheld the simulation. Finance review remained independent.
The OPEN incident, five historical references and three creation events were
preserved. The other creator's delivery position remained unchanged.
The disposable server shut down after reconciliation.

## Development deployment

The application-only replacement used the verified candidate with Flyway
and SQL initialization disabled and Hibernate validation enabled. JPA startup,
loopback health and unauthenticated rejection of both identity and incident
requests passed. Preserved snapshots show 14 successful migrations, zero
pending, 20 tables, 32 foreign keys, 100 enforced checks and zero orphans.
Business-data fingerprints, table counts and runtime permissions matched.
The V14 backup and rollback executable were checksum-verified. Physical backup
restoration was not tested. Simulated records remained isolated.

The preview creates no durable plan, approval, communication, financial
decision or resolution. Future adoption requires fresh authorization,
evidence validation and transactional auditing.

## Checkpoint C5 — Manual browser verification accepted

The operator personally verified all 13 cases in the isolated simulation.
All passed, with zero failures and zero skips. These operator-attested
observations are separate from the 1,260 automated cases.

| Cases | Observations |
|---|---|
| PLAN-01–07 | The populated plan linked supplier clarification to its evidence, advised checking supply and allocation, kept the 200-unit shortage conditional and recommended independent Finance review without executing actions. |
| PLAN-08–13 | At 1,000 received and zero outstanding, delivery verification replaced clarification. The plan requested a fresh inventory count and withheld the stale simulation. The OPEN history, five references, three creation events and independent Finance review remained intact. |
