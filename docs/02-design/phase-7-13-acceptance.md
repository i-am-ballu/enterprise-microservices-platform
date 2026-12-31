# Phase 7.13 — Audited delivery incident creation and evidence correlation

Technical and development acceptance passed. Publication and independent GitHub verification remain separate closure steps.

## Accepted command

Incident Management owns the internal synchronous [creation command](audited-delivery-incident-creation.md).
It accepts a positive order ID and an explicit positive PO-line ID. Procurement supplies
the authoritative receipt assessment and validates source membership. Incident Management
reruns deterministic detection inside the transaction. Only a supported `PARTIAL_DELIVERY`
can open an incident. A 1,000-unit order and delivery claim with 700 eligible units
support a 300-unit discrepancy. An independent additional 300 removes the finding.
The existing incident stays OPEN and its original evidence and audit history remain intact.

The actor comes from trusted authentication. An active Procurement Executive needs
both the authority and current IAM membership. The PO creator may initiate. A recorder
or reviewer anywhere in the order's warehouse history cannot initiate, even after a role
change. Persisted simulation flags must agree across related records. They cannot
authenticate ingestion provenance, so simulated data grants no self-involvement exemption.

## Atomicity and replay

The command rejects ambient transactions and verifies a fresh writable repeatable-read
transaction with autocommit off. It checks current IAM membership, locks the order's
receipt range before the PO, protects related sources and review histories, rechecks
authorization and locks incident candidates before ordinary snapshot reads. Evaluation
and persistence share the transaction. Different lines of one order also serialize.
This is application-level serialization. V14 has no database-wide active-incident
uniqueness constraint. Future writers must coordinate. Deadlocks and timeouts fail the
operation and require a fresh transaction for any subsequent attempt.

The active identity is PO, explicit line, incident type and OPEN status. A new finding
creates one OPEN Business Case and one OPEN, UNASSESSED delivery incident. An authorized
replay returns `ALREADY_OPEN` and the same IDs only after checking current eligibility,
the single-member case, prior audit and evidence. It appends no creation events.
Overlapping PO-wide scope, ambiguous candidates and resolved occurrences fail closed.
Uncertainty, insufficient evidence and absent eligible findings produce no writes.

Evidence Management records distinct validated references to the PO, line, supplier
claim, contributing GRNs and receipt lines. The single-receipt example yields five.
A delivery claim is a statement, not physical receipt proof. References do not freeze
source payloads. Three mandatory successful events share one server-generated correlation
UUID and the initiating user — `BUSINESS_CASE_CREATED`, `DELIVERY_INCIDENT_CREATED`
and `INCIDENT_EVIDENCE_CORRELATED`. Case, incident, references and audits commit together
or all roll back. Failed attempts have no separate durable audit event.

## Automated acceptance

| Unique coverage | Passed |
|---|---:|
| Database-independent standard tests | 671 |
| Database-backed standard tests | 413 |
| Separate incident FK and GRN diagnostics | 3 + 2 |
| Historical V11, V12 and V14 physical cases | 11 + 1 + 9 |
| Phase 7.13 physical cases | 9 |
| Total | 1,119 |

The 85 standard classes contributed 1,084 passes. The diagnostics brought B1 to 1,089.
The six targeted cases passed in both Asia/Kolkata and UTC. These repeats and the
observer rerun add no unique cases. The accepted runs had no failures, errors or skips.

### Disposable MySQL acceptance

| Scenario | Verified result |
|---|---|
| Sequential replay and disappearance | Same IDs on replay, historical incident preserved after the final receipt |
| Invalid evidence | Named source-ID constraint rejected the insert and all creation writes rolled back |
| Late audit failure | Injected failure after mandatory audit persistence rolled back the transaction |
| Same identity | One creation and one replay |
| Different lines | Two distinct cases and incidents |
| Winner rollback | Waiting creator committed exactly once |
| Concurrent additional receipt | Waiting creator found no supported discrepancy |
| Concurrent warehouse review | Committed unresolved review and its audit survived, creator returned REVIEW_REQUIRED |
| Concurrent role removal | Previously authenticated actor was denied after membership deletion committed |

Six InnoDB transaction edges matched distinct worker connections with waiting and granted
record locks. Three used the GRN order index, two the GRN primary key and one the
membership primary key. The launcher's parser truncated `LOCK WAIT` at the space.
Maven had already passed all nine cases. Recovery compared each complete 19-field log
record with its Surefire case, retained the original validation requirements and
reconciled all 20 table counts and 32 FKs without another test run. Five cases, five
incidents, 25 evidence references, 15 creation events and one review event survived.
Controlled shutdown preserved disposable storage and the original failure evidence.

One restricted disposable account performed migrations and runtime work. It retained
DDL and schema-history permissions, limiting conclusions about runtime-only grants.
Administrator observation was separate from business operations.

## Development verification

Application-only replacement used the packaged executable on loopback with Flyway
disabled for this startup, Hibernate validation and SQL initialization disabled.
All 14 historical migrations matched, with zero pending. V14 retained 20 tables,
32 foreign keys, 100 enforced checks and zero orphans. All five metadata snapshots
and business-data fingerprints agreed across backup, maintenance and deployment.
Runtime checks covered 15 reads, 12 zero-row locking queries and effective INSERT
metadata on the four write targets. No development incident fixture was written.
The fresh private backup and prior executable were checksum-verified. No physical
backup restore or application rollback was performed.

The operator attested to 14 passing Postman requests with response assertions.
Both health checks returned 200. Procurement Executive, Warehouse Manager and
Authorized Finance User each passed login and identity checks (200) and prohibited
access rejection (403). Anonymous access, incorrect password and invalid token
returned 401. These manual checks are separate from automated coverage and do not
exercise an incident-creation endpoint.

No public creation API, Angular workflow, automatic resolution, recurrence, reopening,
business impact calculation, AI investigation, supplier outreach, invoice approval,
payment processing or production deployment is included.
