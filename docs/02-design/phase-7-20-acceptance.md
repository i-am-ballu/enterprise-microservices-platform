# Phase 7.20 — Human approval and invoice review

## Scope and authority

The [workflow and REST contract](invoice-review.md) covers one recommendation, REQUEST_FINANCE_REVIEW. Procurement initiates a referral from an owned open incident. The server chooses the independent Finance assignee. Review access requires current membership and a resource-specific assignment. It conveys no general incident access.

Finance starts a pending review, then explicitly approves or rejects with a reason and the current evidence version. Approval requires eligible receipt, order and invoice quantities to match, plus supplier, invoice identity, source, currency and exact line and total checks. Contract price, tax, terms and liability still require independent verification. No payment, incident resolution or supplier communication follows.

The command transaction couples review state, decision evidence and mandatory audit. Failure rolls back the command. Policy denials have a separate audit path. Database constraints and locking protect duplicate referrals and competing decisions. The runtime can append audit and decision records but cannot update or delete them. Administrators remain outside that guarantee.

## Automated acceptance

| Distinct coverage | Cases |
|---|---:|
| Standard Java regression across 96 classes | 1,211 |
| Guarded invoice review integration | 4 |
| Incident and GRN integrity diagnostics | 5 |
| Angular | 40 |
| Previously accepted physical cases, including the scenario lifecycle | 31 |
| New isolated invoice review physical cases | 9 |
| **Cumulative unique automated cases** | **1,300** |

The standard-test run contributed 1,220 distinct Java cases including integration and diagnostics. Migration initialization, repeated lifecycle executions, browser captures and launcher controls add no cases. The inherited UPDATE preflight stopped before standard-test migration. Scoped runtime rights and fixture separation preceded the successful run.

Fresh V15 installation and populated V14 upgrade passed in isolation. Nine physical cases covered referral replay, authorization, mismatch, stale receipts, audit rollback, conflicting decisions, monetary inconsistency, assignment withdrawal and membership revocation. Two InnoDB dependencies were observed.

## Isolated browser scenario

The Procurement run established two referrals. A focused Finance run used new isolated fixtures through authenticated application commands. The records belong to separate runs. Both reviews entered UNDER_REVIEW. One was rejected independently. Approval of the other was blocked at 700 eligible units against 1,000 ordered and invoiced. After 300 additional units the previous evidence version was rejected. Refresh and explicit simulated approval completed that review.

The HTTP record establishes both 409 responses. Unchanged screenshots alone cannot establish a response status. Reconciliation verified four decisions, two referrals, two denials, monetary links and 42 foreign keys. Interrupted launcher attempts contribute no passes. The isolated server shut down.

## Development deployment

The V14 backup was restored to a private instance. A temporary-file read at end-of-file caused the first verification stop. Rewinding the file and independently comparing all 20 SQL counts, schema, history and row fingerprints verified the restoration. The private server shut down. A later grant parser rejected a leading newline before REVOKE before any grant was sent. Maintenance continuation verified the exact plan and the original state, then checked each of 21 V14 scope statements and three V15 grants separately.

V1–V14 source bytes were unchanged. The deployment recorded V15 checksum 1240061823, 23 tables, 42 foreign keys, 110 enforced checks and zero orphan relationships. All previous table data and migration history were preserved. The three new tables were empty. Runtime IAM reads are restricted to SELECT. Evidence references, assignments, decisions and audit history have SELECT and INSERT only. Review state also requires UPDATE.

The candidate started with Flyway and SQL initialization disabled and Hibernate validation enabled. The assigned Finance policy was enabled. Deployment checks recorded JPA readiness, HTTP 200 UP and anonymous HTTP 401 responses for identity, incident listing and invoice reviews. Postflight schema and grant fingerprints matched prestart. These database findings describe deployment time. Restoring an older executable alone cannot reverse V15.

## Operator review and limitations

The operator personally reviewed the verified isolated screenshot gallery and confirmed **VIS-01 through VIS-07 passed (7/7)**. These visual observations are separate from the 1,300 automated cases.

| Check | Operator-confirmed observation |
|---|---|
| VIS-01 | Both Procurement referrals and their confirmation states |
| VIS-02 | Finance queue and initial review details |
| VIS-03 | Both START transitions |
| VIS-04 | Blocked approval presentation during the quantity mismatch |
| VIS-05 | Refreshed reconciliation after the additional receipt |
| VIS-06 | Approved and rejected decision histories |
| VIS-07 | Monetary evidence and readable workspace controls |

The operator reviewed screenshots. The automated HTTP evidence establishes the mismatch and stale-evidence 409 responses.

The dashboard still says incident management and business records are unavailable. Correct this outdated message in the next frontend milestone while retaining role-specific navigation. Development deployment and simulated decisions establish no production release or real financial approval.
