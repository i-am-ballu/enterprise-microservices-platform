# ResolveAI — System Architecture

## Status and decision basis

This document describes the proposed Phase 2 architecture for the initial ResolveAI competition MVP. It is a design document; it does not describe implemented or tested software.

### Confirmed decisions for this design

- One deployable modular monolith: a Java 21 / Spring Boot backend, with an Angular frontend.
- MySQL is the relational database; Spring Data JPA and Hibernate provide persistence through the MySQL dialect and driver selected for the application.
- Spring Security and JWT protect the REST API.
- MVP identity uses local seeded application users stored in MySQL. Users may hold multiple explicitly assigned human roles. Approval eligibility is a scoped permission/assignment, not a separate role.
- OpenAI API may assist with evidence analysis, explanations, and recommendations only.
- Backend tests use JUnit 5 and Mockito; frontend tests use Angular testing tools.
- Business calculations, validation, authorization, approval transitions, and resolution decisions are deterministic application logic.
- The first demo uses clearly labelled simulated records and simulated supplier follow-ups. It does not execute payments or make real external commitments.
- The procurement, evidence, incident, impact, investigation, approval, coordination, verification, and audit responsibilities below are logical modules in one application, not separately deployed services.
- Incident Management is the application-level workflow orchestrator. Modules expose service interfaces to consumers and do not call back into the orchestrator.
- Delivery Incident and Invoice Review are separate business aggregates. A Business Case groups related issues; the MVP demo links one delivery incident and one invoice review issue.
- GRN source records are immutable. Corrections supersede originals through explicit relationships; Warehouse Managers handle receipt corrections and conflict review.
- Critical business state changes and their mandatory audit records commit in the same MySQL transaction. If mandatory audit persistence fails, the critical operation rolls back.

These decisions are proposed for the architecture based on the Phase 2 instructions. Phase 1 described database and detailed backend architecture as not finalized; this document does not imply that implementation or customer validation has occurred.

### Assumptions and open questions

- **Assumption:** the initial MVP can use one MySQL database and one application deployment, with a single-organization demo context. Tenant isolation and SaaS tenancy are outside this design until decided.
- **Assumption:** the Angular app is served as static assets, either by a small web server or a hosting service, and calls the Spring Boot API over HTTPS. Exact hosting is open.
- **Assumption:** seeded local application users are sufficient for the MVP. Refresh and long-term signing-key rotation remain open. External identity providers and federation are future considerations.
- **Open:** exact API versioning, pagination, upload limits, retention policy, backup/recovery objectives, production monitoring, and deployment platform need decisions before a production deployment.
- **Open:** whether any non-demo integrations or document upload/extraction will be included. Phase 1 prioritizes structured demo records; real ERP integrations and document extraction are not assumed here.

## 1. Architecture overview

ResolveAI runs as one Spring Boot process with logically separated backend modules. Each module owns its domain rules and persistence access. Incident Management orchestrates the application workflow by calling module service interfaces; modules do not call back into Incident Management. Angular communicates with the application through a versioned JSON REST API. MySQL stores business records, workflow state, seeded users, and audit events.

The MVP workflow is: ingest structured business records; create a Business Case grouping a delivery incident and invoice review issue; detect and investigate the delivery incident; calculate impact; prepare recommendations; obtain authorized human decisions where required; coordinate simulated follow-ups; ingest updates; verify delivery from valid evidence; and preserve an audit timeline. Delivery Incident and Invoice Review retain independent lifecycle states.

The application is modular by package and service interface, not distributed across a network. Incident Management is the workflow orchestrator and calls module interfaces in sequence. Modules do not call the orchestrator, and no module writes another module's tables or repositories. Calls are synchronous for the initial workflow. In-process events may be used as notifications, but not as a substitute for ownership interfaces; no message broker is required.

## 2. High-level architecture

```mermaid
flowchart LR
    U[Business user] -->|HTTPS / JSON REST| A[Angular application]
    A -->|JWT bearer token| API[Spring Boot REST API]
    API --> SEC[Identity and Access]
    API --> INC[Incident Management<br/>workflow orchestrator]
    INC -->|service call| PROC[Procurement]
    INC -->|service call| EVID[Evidence Management]
    INC -->|service call| IMP[Business Impact Analysis]
    INC -->|service call with evidence and impact| AI[AI Investigation]
    INC -->|service call| APR[Approval Management<br/>Invoice Review]
    INC -->|service call| COORD[Coordination]
    INC -->|service call| VER[Resolution Verification]
    PROC -.->|owned query / update result| INC
    EVID -.->|source-linked evidence result| INC
    IMP -.->|deterministic impact result| INC
    AI -.->|advisory analysis result| INC
    APR -.->|invoice decision result| INC
    COORD -.->|simulated follow-up result| INC
    VER -.->|verification result| INC

    EVID -->|owning service interface| PROC
    VER -->|evidence snapshot query| EVID
    SEC -.->|authenticated principal / permissions| INC
    INC -->|mandatory audit call within owner's transaction| AUD[Audit Management]
    PROC -->|mandatory audit call within owner's transaction| AUD
    APR -->|mandatory audit call within owner's transaction| AUD
    AI -->|permitted analysis request| OAI[OpenAI API]

    subgraph CASEGROUP[Business Case grouping — not module dependencies]
        CASE[Business Case<br/>grouping owned by Incident Management]
        DIN[Delivery Incident<br/>owned by Incident Management]
        IRI[Invoice Review Issue<br/>owned by Approval Management]
        CASE --- DIN
        CASE --- IRI
    end
    DB[(One shared physical MySQL database<br/>module-owned tables; no direct cross-module writes)]
```

Solid arrows from Incident Management to modules show orchestrator service calls; dashed arrows back show returned results, not callbacks or dependencies on the orchestrator. Incident Management obtains deterministic impact results from Business Impact Analysis and supplies those results with evidence to AI Investigation. Resolution Verification queries Evidence Management only, which obtains procurement information through Procurement. The Business Case subgraph shows grouping relationships, not module dependencies. MySQL is one shared physical database; each module accesses only its own tables through its repositories. Database access is omitted as module arrows so the diagram does not imply unrestricted access. The OpenAI connection is outbound and limited to AI Investigation.

## 3. Backend module responsibilities

Each module owns its domain behavior and persistence. Cross-module operations use documented service interfaces and pass identifiers or immutable result objects rather than sharing repositories or changing another module's records.

### Identity and Access

Phase 1 provides read-only account lookup through `IdentityService`. Its immutable `UserInfo` snapshot includes identity, display name, active status and effective role codes. General lookups preserve inactive users for historical references and return no roles for them. Active lookup reports the same error for missing and inactive users. A successful lookup does not verify credentials or authorize any action.

New service transactions use MySQL repeatable reads for a consistent account and role snapshot. Calls inside an existing transaction inherit its isolation. Active accounts use one role-code projection regardless of assignment count. Callers must recheck eligibility for sensitive operations.

#### Phase 2 password security

`PasswordService.encode` uses Spring Security's `DelegatingPasswordEncoder` with BCrypt as its only registered algorithm. Each encoding uses a fresh salt. The 68-character `{bcrypt}` value fits V1's `password_hash VARCHAR(255)`. Only persistence code should receive this value. Keep raw and encoded passwords out of logs, exceptions, audit details and responses.

Demo, test and production share the main `application.properties` settings `resolveai.security.password.min-length=8` and `resolveai.security.password.max-length=20`. New passwords and future password changes must use `PasswordService.encode`, which validates this inclusive range in Unicode code points. Startup rejects nonpositive minimums, minimums above 72 and maximums below the minimum.

The 8–20 range is a deliberate ResolveAI product decision. [NIST SP 800-63B-4, section 3.1.1.2](https://pages.nist.gov/800-63-4/sp800-63b.html#passwordver) requires a minimum of 15 characters for single-factor passwords, permits a minimum of eight for passwords used only within multi-factor authentication, and recommends supporting at least 64 characters. The ResolveAI minimum falls short of the single-factor requirement and the maximum limits longer passphrases.

Both creation and verification reject blank input, malformed Unicode and values exceeding 72 UTF-8 bytes. For example, 18 four-byte code points fit, while 19 exceed the byte limit. Inputs are never trimmed, normalized or truncated. Invalid creation input raises `IllegalArgumentException`. Verification returns false for invalid input and ignores the creation length range so older passwords remain verifiable.

Cost 12 increases the CPU work per guess. Each increment approximately doubles the work. Benchmark latency and concurrent throughput on deployment hardware before enabling login. Verification accepts only prefixed BCrypt revisions 2a, 2b and 2y with costs 04 through 14. The upper bound limits work requested by stored data. Review this bound and the format checks before changing algorithms or importing hashes. Future upgrades should re-encode after successful verification when the raw password is available.

See [Spring Security password storage](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html) and the [OWASP password storage guidance](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html).

#### Phase 3 business role catalog

After V1 creates the identity tables, Flyway applies `V2__seed_business_roles.sql` once per schema. A single insert creates `PROCUREMENT_EXECUTIVE`, `WAREHOUSE_MANAGER` and `AUTHORIZED_FINANCE_USER`. MySQL generates the IDs. Reference roles by code because IDs can differ between databases. V2 creates no accounts or assignments. Finance actions still require a scoped review assignment.

Before the first V2 run, verify that V1 succeeded, the migration account can insert roles and the role table is empty. If rows already exist, stop and investigate their provenance and assignment references. V1's unique key rejects conflicting inserts. V2 neither overwrites nor skips existing rows. After success Flyway skips the applied version. Later catalog changes require a new migration.

Verify on `resolveai_test_db` first with `./mvnw -Dtest=RoleRepositoryIntegrationTest#v2SeedsPermanentBusinessRoles test` from `backend/resolveai-api`. The guarded context runs Flyway before the test transaction. Catalog rows persist across test rollbacks. IAM fixtures read the seeded roles and fail if an entry is missing.

#### Phase 4 demo account bootstrap

The [local provisioning command](demo-provisioning.md) requires explicit profile and flag activation in a non-web process. It verifies the development database and MySQL account before creating missing demo users and their bootstrap assignments in one transaction. Flyway owns the permanent role catalog. Normal startup creates no demo accounts.

#### Phase 5 authentication

[Login and access tokens](iam-authentication.md) use Spring Security Resource Server with HS256, a 30-minute default lifetime and current IAM account checks per request. Only login and basic health are public. The current-user endpoint requires bearer authentication. The non-web provisioning profile requires no signing key.

Security responsibilities across the planned modules include the following.

- Authenticate local seeded application users stored in MySQL and validate JWTs using the configured signing/verification arrangement.
- Resolve the authenticated principal and explicitly assigned, potentially multiple human roles and scoped permissions for each request. AI is a system actor, not a human user role.
- Apply authorization policies at API entry points and enforce sensitive-action permissions in application services as well.
- Provide identity/authorization interfaces to other modules; never let AI supply or elevate an identity or permission.
- Record relevant authentication and denied-action outcomes in the audit trail without storing credentials or tokens.

### Procurement

Phase 7.1 adds Procurement-owned supplier and product masters in V3. One product may appear on orders from multiple suppliers. There is no direct supplier-to-product foreign key. Narrow repositories expose ID and code lookup, active code lookup, existence and save. Deactivate records to retain historical references. Future mutation workflows must enforce authorization and audit requirements.

Constructors strip surrounding whitespace and uppercase stable business codes and unit codes with `Locale.ROOT`. Names and descriptions retain their case. Supply canonical codes for repository lookups. Use consistent unit codes without implicit conversion. Each record requires explicit active and simulation flags. Future workflows must prevent unintended mixing of simulated and real records.

#### Phase 7.1 verified milestone

Flyway V3 created the Supplier and Product master tables in both the test and development databases. Existing IAM records were preserved. No supplier or product records were seeded.

IAM and Procurement now use direct JDBC timestamp extraction. All 177 backend regression tests passed, and the development health endpoint returned HTTP 200.

#### Phase 7.2 purchase order persistence

V4 adds the [order header and line persistence contract](database-er-diagram.md#phase-72-purchase-order-persistence). Procurement normalizes stable, globally unique order numbers by stripping surrounding whitespace and uppercasing with `Locale.ROOT`. The business date uses `LocalDate` without past or future restrictions. MySQL generates the separate UTC creation timestamp. Orders start in `OPEN`, the sole supported status. Receipts and incident resolution do not change it. Further lifecycle decisions are deferred.

The header references a supplier and stores a scalar IAM creator ID. Lines reference their order and product. Entity relationships are lazy and unidirectional without delete cascades. Constructors reject inactive or simulation-incompatible masters. Lines copy the product code, description and unit directly from the product into non-updatable fields. Historical reads use these snapshots even after master deactivation or changes. Quantities must be positive and exactly representable at scale four using `RoundingMode.UNNECESSARY`.

Repositories support save, ID and canonical order-number lookup, number existence, individual line lookup and ascending lines per order. There is no order creation endpoint or workflow. Future transactional services must derive the creator from the authenticated context, authorize the operation, revalidate current master availability and matching simulation flags with concurrency protection, and require at least one valid line. The header, lines and mandatory audit records must commit atomically.

#### Phase 7.3 supplier delivery confirmation persistence

Each [supplier confirmation](database-er-diagram.md#phase-73-supplier-confirmation-evidence) records one statement for one order line in one supplier document revision. The entity derives the order and supplier from the line and validates the simulation context. It uses the snapshot unit. The shared exact quantity check rejects rounding. Only delivery claims allow zero.

A claim of 1,000 units alongside a valid receipt of 700 leaves warehouse evidence at 700. Repeated statements, commitments and corrections never accumulate into warehouse quantities. Saving evidence has no effect on orders, incident conclusions or invoice decisions.

The constructor accepts an offset-aware promise, converts it to UTC and requires millisecond precision. Historical commitments are allowed. Ingestion must explicitly resolve missing or ambiguous source timezones without consulting the JVM default. Both promise and recording fields use direct JDBC local date-time mapping.

Statements are immutable in Hibernate. A correction explicitly links a new record to an existing lower revision with the same exact supplier document reference, type, supplier, order, line and simulation context. This backward-only construction prevents cycles and self-links through the entity API. No link is inferred from quantities or timestamps. The repository returns histories in recording-time and ID order without aggregation.

Future authorized, audited ingestion must distinguish identical re-imports, conflicting payloads under a matching identity, separate evidence and explicit corrections. Compare original references and evidence content even where case or accent differences collide under MySQL collation. Send ambiguous cases for manual review. Recheck predecessor history, simulation and revision consistency transactionally, handle concurrent uniqueness conflicts and reject cycles. Database uniqueness prevents duplicate keys and branching. Direct SQL writers could bypass application immutability and cross-row checks. No ingestion workflow is exposed in Phase 7.3.

#### Phase 7.4 warehouse receipt persistence

[GRN headers and lines](database-er-diagram.md#phase-74-warehouse-receipt-persistence) preserve warehouse evidence separately from supplier claims. The header derives the supplier from its order and checks the simulation flag. Lines share that context through the same order and reference the original PO line snapshot. A supplier claim of 1,000 cannot substitute for either of two independent warehouse receipts of 700 and 300. The repositories return history only. They do not aggregate quantities or decide eligibility.

The [isolated MySQL 26.7.0 diagnostic](grn-zero-reference-investigation.md) found that both zero-valued links could persist as orphans on generated-ID inserts despite enabled foreign-key checks. Both probes rolled back. The internal cause is unconfirmed. Procurement rejects nonpositive target IDs at construction. V7 independently requires each stored link to be NULL or positive, including for direct SQL writers. The V6 composite foreign keys continue to enforce the parent scope. A positive identifier can still identify the row itself or participate in an invalid chain.

Source status is immutable. Duplicate and correction links are exclusive. The constructor requires a persisted, non-duplicate target with the same supplier, order and simulation context. A replacement of the same source number requires a higher explicit revision. A different number can carry its own revision and must explicitly reference its predecessor to represent a correction. Never infer a revision from a collision, chronology or quantity. Each effective correction replaces the complete prior document and all its lines. Do not interpret a replacement as a delta.

Future Procurement services must authenticate the Warehouse Manager, derive the recording user, validate current evidence and simulation context, and atomically persist a complete document with at least one line and its mandatory audit record. Under concurrency protection, verify canonical targets, predecessor chronology, complete acyclic chains and the current successor before inserting. Allow equal millisecond timestamps only with proven predecessor ordering. One direct successor is permitted. A failed or rejected attempt must not consume that link or invalidate prior evidence. Distinguish a rejected attempt from an authorized effective cancellation or reversal. A link alone never determines eligibility.

Before operational aggregation, implement durable conflict detection and connect the [internal Warehouse Manager recorder](#phase-710-warehouse-receipt-review) to an authorized review workflow. Preserve ambiguous, insufficient or conflicting evidence for review outside the countable set. Match the entire document and its lines to resolve identical re-imports idempotently. Review conflicting payloads and ambiguous repeated physical lines before counting. A later duplicate finding must be an authorized, audited decision referencing unchanged source evidence. V6 adds no review table, mutable flags or workflow. Database constraints alone cannot enforce immutable history against direct SQL writers.

#### Phase 7.5 invoice source persistence

Procurement owns immutable invoice headers and lines. Repositories save new records and return candidates by order, supplier and external number or source, invoice and PO line. Generated IDs distinguish documents sharing a supplier invoice number. V8 provides no database-level retry idempotency. A future authorized, audited ingestion service must establish durable identity, distinguish repeated physical entries from accidental duplicate lines and persist a complete document atomically. Multiple lines may reference the same PO line. Never silently merge invoices or generate revisions on collision. Duplicate detection and corrections are deferred.

Invoices may precede receipts. Partial billing and overbilling retain the full positive supplier quantity in the historical PO-line unit. Ingestion must explicitly reconcile different source units before storage. Master changes and deactivation cannot reinterpret the PO snapshot. The supplier's stated total, line amounts and unit prices are independent evidence. Arithmetic discrepancies never trigger recalculation or rejection. Tax, freight, exchange, credit notes, payable calculations and payments are outside V8.

For a simulated 1,000-unit order and matching supplier claim, a 700-unit receipt leaves the invoice at 1,000. A further 300-unit receipt leaves its IDs, timestamp, amounts and billed quantity unchanged. A single 1,000-unit receipt likewise leaves the 1,000-unit invoice intact. Only warehouse evidence can establish receipt. Approval Management owns the future separate Invoice Review, which starts at `PENDING_REVIEW` and remains pending when delivery resolves in the demo. V8 records no review decisions or discrepancy calculations.

#### Phase 7.6 inventory and production evidence

Procurement owns immutable inventory snapshots and PO-line production requirements. One availability scope applies per product and simulation context. Sources provide total production-eligible stock including released receipts already reflected in the balance and excluding unavailable, rejected, quarantined and otherwise reserved stock. Never create snapshots from GRNs or add receipt quantities to the inclusive balance. Movements between observations cannot be reconstructed from receipt dates alone.

Filter observations by both effective time and recorded knowledge time (inclusive) before selecting the latest effective timestamp. Return all ties. IDs only order results. Explicit zero is known at observation time. Absent, stale, conflicting or incompatible evidence leaves impact unknown. Future services must establish freshness, scope, authorized ingestion, audit and explicit unit reconciliation before accepting mismatched source units. Preserve the original source and reconciliation evidence. Never relabel historical quantities after a master change.

Demand inherits the PO-line unit. Preserve repeated sources and multiple observations without summing, deduplicating, replacing or inferring revisions. Allocation, competing demand, correction identity and supersession remain open. Supplier claims, delivery commitments, warehouse receipts, usable stock and invoice quantities have distinct meanings. Missing commitments cannot establish zero inbound. Future automated impact analysis requires structured or explicitly traceable completeness evidence for other eligible supply usable by the deadline. Independent inbound persistence is deferred.

In the simulated 1,000-unit order, claim and invoice scenario, a 700-unit receipt and independently observed 700 usable units support a conditional shortage of 200 against 900 demand only with verified zero other usable inbound and no competing allocation. A later 300-unit receipt and independent 1,000-unit balance preserve the earlier evidence. Persistence performs no calculation or approval.

#### Procurement workflow responsibilities

- Own structured purchase orders, line items, supplier confirmations, GRNs, invoices, inventory snapshots, production requirements, and their source/status metadata for the MVP.
- Validate external record input and preserve source and simulated/real labelling.
- Store immutable GRN source records and explicit correction/supersession relationships; never silently overwrite or delete an original. Warehouse Managers handle receipt corrections and conflict review. Record conflict decisions and source references in audit history.
- Implement deterministic GRN validity and aggregation: unique GRN ID, PO and product/line reference, positive quantity, receipt date, and accepted/posted status; exclude duplicates, cancelled, reversed, rejected, and superseded records; flag unresolved conflicts; treat missing required fields as insufficient evidence.
- Expose read and authorized update service interfaces. Other modules cannot modify procurement records directly.
- Own procurement source records for invoices, but expose them to Approval Management through a read interface. Approval Management owns the separate Invoice Review aggregate and its status transitions.

### Evidence Management

[Phase 7.9 acceptance](phase-7-9-acceptance.md) confirmed [internal observation persistence](evidence-management.md) at V13 on both databases. The package-private repository appends within an existing writable transaction and returns bounded history. Incident Management will orchestrate operational association through explicit interfaces. The following service responsibilities remain future work.

- Build traceable evidence sets from procurement records and other available structured evidence.
- Retain references to source record IDs, source type, timestamps, and whether information is simulated.
- Distinguish what each record supports: PO ordered quantity, supplier confirmation/dispatch claims, valid GRNs as warehouse receipt, invoice requested payment, and production requirement.
- Surface missing, duplicate, invalid, superseded, or conflicting evidence and uncertainty. Supplier confirmation and dispatch evidence never count as receipt.
- Provide source-linked evidence snapshots through read-only service interfaces to Incident Management, Business Impact Analysis, AI Investigation, and Resolution Verification. Obtain procurement information through Procurement; do not expose direct repository access.

### Incident Management

#### Phase 7.7 persistence boundary

The verified development and isolated test baseline is V11. V10 introduced the two aggregates. On MySQL 26.7.0 its order index allowed an incident without a matching order when the optional line was null. V11 isolates the mandatory FK on `idx_delivery_incident_order(purchase_order_id)`. Keep the optional composite relationship on its own index. Treat a nullable suffix on an index supporting a mandatory FK as a review trigger. Check inserts, updates, parent changes and concurrent transactions before accepting a replacement. See the [investigation](incident-order-fk-investigation.md) and [acceptance record](phase-7-7-acceptance.md).

`com.resolveai.incident` uses a mandatory lazy association from incident to case and scalar IAM and Procurement identifiers. Narrow repositories support persistence, case number and status searches, case and order history, and open candidates by exact order, line and type. Null line scope matches only order-wide candidates. No public lifecycle mutations or delete methods are exposed. UTC DATETIME(3) fields use direct LocalDateTime JDBC extraction. Creation and detection times are database generated.

The incident module owns Business Cases and Delivery Incidents. Only the mandatory lazy case association uses another entity. Creator, PO and optional PO-line IDs are scalar references across modules. A null line identifies only PO-wide candidates. Retain all matches. Neither a unique case number nor a generated incident ID establishes business incident identity. Never allocate numbers using MAX(id) + 1. Preserve historical resolved occurrences without reopening or inferring recurrence.

Derive simulation context from the referenced PO through Procurement. An empty case has no established context. V10 cannot prevent mixing real and simulated issues. Future transactional services must enforce one context across all linked issues and evidence. Require a truthful authenticated human case creator until a system actor model is approved. Never invent a user or attribute autonomous actions to an arbitrary human.

Before operational creation or mutation, approve and enforce business identity, retry idempotency, concurrent detection, recurrence and lost-update protection. Require current role authorization, validated evidence and mandatory audit writes atomic with each critical change. V10 exposes no such workflow. Only successful deterministic verification of current eligible receipts can support delivery closure. Recording a further 300 units after 700 does not itself resolve an incident, change inclusive inventory, close the case or approve the invoice. A pending Invoice Review remains independently owned by Approval Management.

#### Future workflow responsibilities

- Detect and track procurement incidents using deterministic rules and available records; the primary scenario is the 300-unit discrepancy between 1,000 ordered and 700 validly received.
- Own delivery incident lifecycle, status, severity/priority fields, evidence links, user-visible summaries, and the Business Case grouping record for the MVP. A Business Case can group the delivery incident and invoice review issue without merging their lifecycle states. Keep the relationship flexible enough for future multiple related incidents and invoices.
- Orchestrate the incident-resolution use case by calling Procurement, Evidence Management, Business Impact Analysis, AI Investigation, Approval Management, Coordination, Resolution Verification, and Audit Management through explicit service interfaces. No module calls back into the orchestrator.
- Show a linked open Invoice Review issue in the Business Case when delivery is resolved; delivery resolution never changes invoice state.
- Close a delivery incident only on a successful resolution-verification result.

### Business Impact Analysis

[Phase 7.14](business-impact-analysis.md) implements the internal read-only assessment for
audited partial-delivery incidents. Incident Management checks creator authority and
correlates historical evidence with current Procurement observations. Business Impact
Analysis keeps the operational status uncertain without verified completeness. Only
the separate simulation can quantify a conditional shortage. Persistent history and
operational inbound completeness remain deferred.

- Calculate ordered, received, missing, invoice, and production quantities with deterministic Java logic.
- Calculate potential shortage only from adequate inventory and inbound-supply data. For the demo, 900 required minus 700 received yields a conditional 200-unit shortage only under the explicit assumptions of zero other usable inventory and no other inbound supply. If required inventory information is missing, impact is unknown.
- Return inputs, calculation, assumptions, and uncertainty so that results can be explained and audited.
- Do not infer financial losses or commitments from absent data.

### Deterministic investigation

[Phase 7.15](incident-investigation.md) adds an internal evidence-linked explanation
of the authorized impact snapshot. Incident Management orchestrates the read.
Investigation distinguishes observed records, current discrepancies, conflicts,
missing information and conditional estimates. It cannot decide supplier fault,
close an incident or issue workflow commands.

### AI Investigation (future)

- Assemble an allowed, minimized evidence context through Evidence Management and deterministic impact results.
- Call OpenAI API to analyze evidence, explain supported findings and uncertainty, and recommend next steps.
- Require findings to cite source record references supplied in context; present model output as advisory and validate/shape it before display.
- Persist the request/result metadata needed for traceability, while avoiding unnecessary sensitive data.
- Never calculate authoritative quantities, determine permissions, mutate procurement or approval records, approve/reject invoices, trigger sensitive actions, or close incidents. AI output is not an authorization.

### Approval Management

- Own the Invoice Review aggregate and its lifecycle, separate from Procurement record ownership and Delivery Incident lifecycle. Business Case links the Invoice Review issue to the delivery incident.
- Represent approval requests, requested action, status, requester, eligible approvers, and human decision history.
- Enforce exact transitions in Java: `PENDING_REVIEW` -> `UNDER_REVIEW`; `UNDER_REVIEW` -> `APPROVED`; `UNDER_REVIEW` -> `REJECTED`. Only an authorized Finance User can perform them; approval/rejection directly from `PENDING_REVIEW` is forbidden. AI cannot change invoice state.
- Return decisions through an explicit interface to the Incident Management orchestrator. Do not execute an action merely because a recommendation exists.
- Model approval eligibility as a scoped permission/assignment, not a separate fifth human role.
- Record approval/rejection and denied attempts in audit history.

### Coordination

- Turn an approved or otherwise permitted plan into internal follow-up tasks and demo supplier messages/responses.
- Mark all demo communications and integrations as simulated; do not send real supplier communications or make external commitments in this MVP.
- Validate that a required approval exists before initiating a gated action, then call the owning module's interface for permitted record updates.
- Track follow-up state and link actions to incidents and audit events.

### Resolution Verification

- Query Evidence Management through its service interface for source-linked evidence snapshots and evaluate explicit deterministic closure conditions. It must not query Procurement records or repositories directly.
- Verify delivery only when sufficient currently valid, non-superseded GRN evidence cumulatively supports the ordered quantity, applying duplicate/correction/status/conflict rules.
- Return a clear pass/fail/insufficient-evidence result, its source references, and remaining linked issues.
- Keep delivery verification independent of invoice approval; a resolved delivery does not resolve invoice review.

### Audit Management

- Maintain an append-oriented timeline for incident detection, evidence references, investigation results, recommendations, approval decisions, follow-ups, record updates, verification, and closure.
- Record actor (user or system), action, timestamp, correlation/incident reference, outcome, and relevant before/after state references where appropriate.
- Accept audit calls through a service interface from modules; callers must not write audit storage directly.
- Protect audit records from ordinary business updates and avoid logging secrets, JWTs, or unnecessary document contents.

#### Phase 7.8 mandatory recording

[Phase 7.8 acceptance](phase-7-8-acceptance.md) confirmed V12 on both databases. A separate disposable MySQL rehearsal verified physical commit, independent readback, rollback after audit flush and protection of both referenced parents.

The owning module verifies the authenticated actor or trusted system origin, permission, target existence, case association and simulation context. It performs its change and invokes the injected `com.resolveai.audit.AuditRecorder` before committing the same writable transaction. `recordMandatory` uses Spring MANDATORY propagation, persists a fresh SUCCESS event and flushes the shared persistence context. Its returned ID is provisional until the owner commits. Validation and persistence errors must propagate. A separate transaction for mandatory success would break atomicity.

Only Audit Management accesses its internal repository. It supports bounded ordered reads and appends. This release wires no business commands or endpoints. Denial and failure storage codes are reserved for later workflows. The absence of an event-level simulation field requires independently traceable source context. See the [recording contract and verification](audit-management.md) and [V12 physical model](database-er-diagram.md#phase-78-audit-persistence).

## 4. Module communication

- REST controllers translate HTTP requests to a module's application service; controllers do not contain domain decisions.
- Modules expose narrow, explicit service interfaces for commands and queries. DTOs/value objects carry identifiers, validated inputs, evidence references, and results.
- Incident Management is the sole application-level orchestrator for the incident-resolution workflow. It calls module service interfaces, including Resolution Verification; Verification returns a result to Incident Management. Modules never call back into the orchestrator.
- A consumer calls the owning module to read or request a change. Coordination requests Procurement-owned updates through Procurement's interface; it does not update Procurement tables itself. Resolution Verification queries Evidence Management, which obtains procurement information through Procurement.
- Calls are synchronous in the first MVP. Each cross-module step uses its own transaction, coordinated by Incident Management; there are no distributed transactions.
- Give each mutating workflow command an idempotency key or equivalent unique command reference. On failure, retain explicit step status and correlation information, retry only retryable/idempotent steps with bounded retries, and expose exhausted or blocked steps for operator review. Manual recovery must resume or compensate the workflow through owning service interfaces and record the recovery in audit history.
- If an internal event is useful for decoupling, publish/handle it in-process and keep it secondary to explicit ownership interfaces. No Kafka or other broker is included.

## 5. Database ownership and transaction boundaries

MySQL is one shared physical relational database for the monolith. Spring Data JPA and Hibernate map module-owned entities to MySQL tables. Each module owns its entities, repositories, and tables. No module can directly write another module's tables; all cross-module reads and requested changes go through the owning module's service interface. A shared physical database does not weaken these ownership rules.

Use Spring transaction management around database work. The module that owns a critical business state transition starts and controls its database transaction. For example, Approval Management starts and controls the transaction for an invoice review transition. It invokes Audit Management's service interface to save the mandatory audit record using the shared MySQL data source and transaction propagation that joins the existing transaction. Audit Management owns audit records only and must never modify business-owned tables. If mandatory audit persistence fails, the owning module's business state change rolls back. Other critical transitions follow the same ownership rule.

Multi-step cross-module workflows use separate transactions per step, coordinated by Incident Management. Each owning module starts and controls the transaction for its own step. Keep transactions short and never hold one open during an OpenAI request or other network call. Store the AI result after the call in its own transaction with request/incident correlation and status. Track completed, retryable, failed, and manually recoverable steps; retry idempotently and provide a manual recovery path through owning interfaces. Do not use distributed transactions or Kafka.

Exact table/schema naming, migration tooling, isolation levels, and retention/backup policies remain implementation decisions.

### Database-generated UTC timestamps

Keep MySQL writer sessions in UTC. For database-generated `DATETIME(3)` columns mapped to Java `LocalDateTime`, use `@JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)`. Direct JDBC extraction preserves the stored date and time fields. Converting through `java.sql.Timestamp` can shift those fields into the JVM default timezone.

Keep MySQL responsible for generating timestamps. Preserve Hibernate's `@Generated` events so Hibernate reads creation and assignment times on insert and modification times on insert and update. Keep these columns `insertable = false` and `updatable = false` in JPA.

## 6. Angular and Spring Boot REST API

The implemented identity endpoints use `/api/auth/login` and `/api/auth/me`. See [Angular sign-in and workspace](angular-authentication.md) for session handling, rendering and local verification.

Angular calls Spring Boot JSON REST endpoints over HTTPS. The API should have a stable version prefix such as `/api/v1` (proposed convention; exact versioning remains open). Requests and responses use explicit DTOs rather than persistence entities. Angular owns presentation and client-side form feedback; Spring Boot revalidates every external input and enforces all business rules and authorization.

The API should support the MVP's incident dashboard/detail and evidence views, structured demo-record intake/update, investigation and impact results, approval requests/decisions, simulated follow-ups, and verification/timeline views. Resource names and endpoint contracts should be documented separately when implementation begins.

JWT is sent in the `Authorization: Bearer` header after authentication. The backend validates the token and authorizes each operation. Configure browser origin policy narrowly for the deployed Angular origin. Use standard HTTP status codes and a consistent JSON error envelope with a stable error code, safe user-facing message, optional field errors, and correlation ID. Never expose stack traces or secrets to clients.

## 7. AI integration and permission boundaries

1. An authorized user requests an investigation or recommendation through the API.
2. Incident Management obtains source-linked evidence through Evidence Management and deterministic impact results through Business Impact Analysis.
3. AI Investigation sends only the context required for analysis to OpenAI API, with secret keys supplied by environment-specific secret configuration and never sent to the browser or logged.
4. The response is checked for schema/format and associated with the supplied evidence references. Unsupported claims, missing citations, and uncertainty are surfaced for review rather than treated as facts.
5. The result is stored as advisory output and shown with sources and uncertainty. A recommendation can become a human action only through normal application workflow and authorization.

The model has no direct database access and no tool/function capability that mutates business state. All writes go through deterministic Java services, which re-check the authenticated user's role and domain rules. AI cannot bypass authorization, approve/reject invoices, change invoice status, authorize payments, send real external commitments, or close an incident. If the OpenAI API is unavailable, the core deterministic discrepancy, impact, authorization, approval, and verification behavior remains available; AI explanation can be marked unavailable and retried by a user.

## 8. Role-based authorization

Apply least privilege in Spring Security and repeat sensitive checks in owning application services. MVP human roles are Procurement Executive, Warehouse Manager, and Authorized Finance User. A user may hold multiple explicitly assigned roles. Approval eligibility is a scoped permission/assignment attached to an authorized user, not a separate fifth role. AI is a system actor, never a human role.

| Role | Intended access |
|---|---|
| Procurement Executive | View procurement incidents and evidence; investigate and coordinate permitted procurement follow-ups; request scoped approval when needed. |
| Warehouse Manager | Create receipt records, handle GRN corrections and conflict review through Procurement-owned interfaces, and view relevant evidence. |
| Authorized Finance User | Review invoice evidence and perform only the defined invoice transitions: `PENDING_REVIEW` -> `UNDER_REVIEW` -> `APPROVED` or `REJECTED`. |

Authentication establishes the user; policy checks determine each action. Approval assignments are scoped and do not create a separate role. Denied sensitive actions are rejected and recorded. AI may analyze evidence and recommend actions but has no user identity or authority.

## 9. Error handling and audit logging

Validate request shape and domain invariants at the API/service boundary. Return a consistent error envelope, for example: `code`, `message`, optional `fieldErrors`, and `correlationId`. Use appropriate 4xx responses for invalid input, missing resources, or denied actions; use 5xx for unexpected failures. Do not disguise partial workflow completion as total success.

Handle OpenAI timeouts, rate limits, and malformed responses as explicit AI-service failures. Keep the underlying incident and deterministic calculations available. Log technical diagnostics with correlation IDs while excluding credentials, JWTs, and unnecessary business-document content.

Audit business-relevant outcomes, including GRN corrections and conflict decisions, record changes, AI investigation request/result references, approvals and denials, simulated coordination, verification, workflow retries/recovery, and closure. Mandatory audit records for critical state changes commit atomically with those changes; failure rolls back the business operation. Audit entries identify human or system actor, source, timestamp, Business Case/issue, outcome, and relevant record references. Retention, tamper-evidence, and access to audit history require later policy decisions.

## 10. Testing strategy

### Backend: JUnit 5 and Mockito

Run timestamp integration tests in separate JVMs with `-Duser.timezone=UTC` and `-Duser.timezone=Asia/Kolkata`, keeping the MySQL session in UTC. After each applicable insert or update, select the same row by key using `CAST(column_name AS CHAR)` and parse the returned text as a local date and time without timezone conversion. Assert exact agreement, including millisecond precision, with both the generated entity value and the value after flushing, clearing and reloading. Comparing two Hibernate reads alone can hide a shared conversion error.

- Unit-test deterministic quantity, GRN validation/aggregation/correction/conflict rules, impact assumptions, authorization, approval transitions, and verification conditions.
- Test module service interfaces with collaborators mocked, including explicit denial and failure paths.
- Add Spring/API-level tests for request validation, JWT/role enforcement, response/error formats, and representative workflow boundaries.
- Run database-backed IAM tests against the dedicated local MySQL schema `resolveai_test_db` on `127.0.0.1:3306`. Use `@ActiveProfiles("test")` and `@ContextConfiguration(initializers = TestDatabaseGuard.class)` on each database-backed test. Keep both test accounts denied access to `resolveai_db`.
- Set `TEST_DB_USERNAME=resolveai_test_app` and `TEST_FLYWAY_USERNAME=resolveai_test_migrator`. Supply `TEST_DB_PASSWORD` and `TEST_FLYWAY_PASSWORD` securely through the environment. From `backend/resolveai-api`, run `./mvnw -Dtest=ResolveAiApplicationTests test` to migrate and validate the test schema. Run `./mvnw -Dtest=IdentityServiceIntegrationTest test` for transactional service tests. Run `./mvnw -Dtest=AppUserTest,UserRoleIdTest,TestDatabaseGuardTest,IdentityServiceTest,PasswordServiceTest,DemoProvisioningRunnerTest,DemoUserProvisioningServiceTest,ProvisioningFailureTest,PasswordPolicyConfigurationTest,CredentialServiceTest,AuthApiTest,JwtSecurityTest,LoginLimiterTest test` for credential-free checks.
- Test OpenAI integration behind a replaceable client boundary with deterministic mocked responses, malformed output, and timeout/rate-limit cases. Tests must not require live model calls.
- Cover the mandatory 1,000 ordered / 700 received discrepancy, conditional 200 shortage vs unknown impact, additional 300 valid receipt, and invoice remaining `PENDING_REVIEW` while delivery resolves.

### Frontend: Angular testing tools

- Unit-test Angular components, services, guards, and form validation with the Angular test tooling selected by the project.
- Test loading, error, denied-action, evidence-source, uncertainty, simulated-action labelling, and role-appropriate UI states.
- Exercise API service behavior with mocked HTTP responses, including standard error envelopes and authorization failures.

Keep tests focused on product rules and module contracts. No test results are claimed by this design document.

## 11. Initial MVP deployment approach

Deploy one Spring Boot application and one MySQL database in a single environment suitable for a competition demo. Serve the compiled Angular app as static assets from a simple web host or the same deployment boundary, and configure it to call the backend API over HTTPS. This hosting arrangement is a practical proposal; the exact provider and whether assets are co-hosted remain open.

Use environment-specific configuration for database connection, JWT signing/verification material, and OpenAI API credentials. Supply secrets through the chosen deployment environment's secret configuration; do not commit them or expose them to Angular. Use schema migration scripts as part of application release, with backups appropriate to the demo's data value. Clearly seed or label demo records and simulated integrations. Provide basic application health visibility and structured logs with correlation IDs, without adding an infrastructure stack beyond what the selected host requires.

The MVP does not require Kafka, Kubernetes, independently deployed services, a service mesh, or other distributed infrastructure. Scale and separate components only if later evidence and workload justify a change.

## Unresolved architecture questions

1. Which deployment host and Angular static-asset hosting arrangement fit the competition demo?
2. What future refresh and signing-key rotation policies will be used? External identity providers and federation are future considerations.
3. Is a single-organization demo context sufficient, or must data isolation support multiple organizations from the first release?
4. Which API endpoint contracts and versioning policy should be finalized first?
5. What data retention, audit retention, backup, and recovery expectations apply?
6. What OpenAI model, data handling policy, timeout/rate limits, and user-facing failure behavior should be selected?
7. Will the MVP accept only structured demo records, or include controlled document upload/extraction?
8. Which deployment-level monitoring and access controls are available from the chosen host?
9. What retention and access policy applies to immutable GRN source records, corrections, conflict decisions, and manual workflow recovery history?

## Phase 7.10 Warehouse receipt review

Procurement owns the [internal review recorder](warehouse-receipt-review.md). A decision concerns an immutable GRN revision and may precede an incident. The caller owns the writable transaction. Procurement locks the receipts, verifies the current Warehouse Manager assignment through IAM, appends the decision and joins mandatory Audit Management recording. The recorder exposes no public command, detection queue or eligibility calculation. Evidence Management stays independent. [Acceptance](phase-7-10-acceptance.md) covers the V14 deployment to both development and isolated MySQL, nine physical cases including four contention scenarios, and independent deployment postflight. The application exposes no Warehouse Review HTTP route or Angular workflow.

The recorder locks GRN rows in ID order, checks active IAM membership under a shared lock and uses current locking reads for request identity and review history. A matching authorized replay returns the original decision ID. A new decision requires the expected contiguous revision and a mandatory success audit in the same transaction. No background process selects an effective quantity or changes an incident, invoice or payment. See [review semantics and limits](warehouse-receipt-review.md).

## Phase 7.11 GRN assessment

Procurement derives [per-line received quantities](grn-validity-and-aggregation.md) from complete order evidence in a repeatable-read snapshot. Audit Management corroborates successful review attribution through a narrow read interface. A confirmed subtotal cannot authorize an operational decision. Durable conflict handling, trusted ingestion and an authorized workflow remain prerequisites for operational use. V14 remains the physical baseline.

[Development acceptance](phase-7-11-acceptance.md) verified the application-only replacement with V14 unchanged. The startup override disabled Flyway after verifying migration history. Future launches must explicitly choose their migration policy. The internal calculation introduced no controller or Angular integration.

## Phase 7.12 procurement discrepancy detection

Incident Management derives [independent receipt, claim and promise assessments](procurement-discrepancy-detection.md) through a Procurement-owned read interface. One repeatable-read transaction covers the complete order and supplier history. Detection has no incident lifecycle side effects, public endpoint or Angular integration. The schema remains at V14.

## Phase 7.13 internal incident creation

An active Procurement Executive may initiate [audited partial-delivery creation](audited-delivery-incident-creation.md) under current IAM and warehouse independence checks. Incident Management owns a fresh transaction. Procurement serializes source reads, Evidence Management correlates scoped observations and Audit Management records three mandatory events. Existing V14 persistence remains unchanged. No public endpoint or automatic lifecycle transition is introduced.

## Phase 7.16 incident read boundary

The [incident read API](incident-read-api.md) provides creator-filtered summaries
and authorized projections of evidence, discrepancy, impact, investigation and
audit data. It preserves the internal calculation and investigation services.
The HTTP layer uses explicit GET permissions, current-role checks, query-level
creator filtering and minimized DTOs. A future Angular dashboard can consume
these contracts. No general case access, write API or AI provider is introduced.

## Human approval and invoice review

See the [Phase 7.20 workflow and REST contract](invoice-review.md) for the scoped Finance assignment, Procurement reconciliation, decision ledger and V15 migration gate. The [acceptance record](phase-7-20-acceptance.md) covers isolated verification and development deployment.
