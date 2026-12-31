# ResolveAI — Database ER Diagram (First Draft)

## Purpose and scope

[Phase 7.10 acceptance](phase-7-10-acceptance.md) establishes the current physical baseline on development and isolated MySQL 26.7.0. V1–V14 provide 19 application tables plus Flyway history, 32 foreign keys and 100 enforced checks. Counts in earlier phases describe those releases. The logical diagram also includes future entities.

This is a logical data model for the ResolveAI procurement-resolution MVP. Flyway migrations define the implemented physical schema. The Phase 7.1 master, Phase 7.2 order, Phase 7.3 supplier confirmation, Phase 7.4 GRN, Phase 7.5 invoice and Phase 7.6 inventory and demand definitions below are approved. The confirmed stack is MySQL with Java 21, Spring Boot, Spring Data JPA, and Hibernate in one Modular Monolith.

The model covers structured procurement evidence, delivery-incident investigation, deterministic impact, invoice review, scoped human authorization, simulated coordination, resolution verification, and audit history. It does not define SQL, Java entities, migrations, multi-tenancy, real ERP integration, document extraction, or payment execution.

Each module owns its tables and repositories. Cross-module reads and requested changes use the owning module's service interface. MySQL is one shared physical database; this does not permit direct cross-module table writes. Multi-tenancy is not assumed.

## Entity descriptions grouped by module

`PK` means primary key and `FK` means foreign key. Names and types are logical; exact MySQL types and generated-key strategy remain open.

### Identity and Access

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `app_user` | `user_id` PK; `username` unique; `password_hash`; `display_name`; `active`; `created_at`; `updated_at` | Seeded local users. Never store plaintext passwords. Deactivate users rather than deleting them so historical user references remain valid. |
| `role` | `role_id` PK; `role_code` unique; `description` | Human roles: Procurement Executive, Warehouse Manager, Authorized Finance User. AI is a system actor, not a user role. |
| `user_role` | (`user_id` PK/FK -> `app_user`, `role_id` PK/FK -> `role`); `assigned_at`; `assigned_by_user_id` FK -> `app_user` (nullable for bootstrap) | Join entity supporting multiple explicitly assigned roles per user. |

### Procurement

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `supplier` | `supplier_id` PK; `supplier_code` unique; `name`; `active`; `is_simulated`; `created_at`; `updated_at` | Supplier referenced by purchase orders and invoice source records. |
| `product` | `product_id` PK; `product_code` unique; `description`; `unit_of_measure`; `active`; `is_simulated`; `created_at`; `updated_at` | A product can be ordered from multiple suppliers. |
| `purchase_order` | `purchase_order_id` PK; `po_number` unique; `supplier_id` FK -> `supplier`; `created_by_user_id` FK -> `app_user`; `status`; `ordered_at`; `is_simulated`; `created_at` | Purchase order header. Also has candidate key (`purchase_order_id`, `supplier_id`) for consistency FKs. |
| `purchase_order_line` | `po_line_id` PK; `purchase_order_id` FK -> `purchase_order`; `line_number`; `product_id` FK -> `product`; `product_code`; `description`; `ordered_quantity`; `unit_of_measure` | Preserve product code, description and unit as immutable order-time snapshots. Unique (`purchase_order_id`, `line_number`) and candidate key (`po_line_id`, `purchase_order_id`) support composite consistency FKs. |
| `supplier_confirmation` | `confirmation_id` PK, `purchase_order_id`, `supplier_id`, `po_line_id`, `supplier_reference`, `document_revision`, `confirmation_type`, `confirmed_quantity`, `promised_at` (nullable), `recorded_at`, `is_simulated`, `source_reference`, `supersedes_confirmation_id` (nullable) | One immutable supplier statement per document revision and PO line. See Phase 7.3 for composite keys. Never counts as warehouse receipt. |
| `goods_receipt_note` | `grn_id` PK; `supplier_id` FK -> `supplier`; `purchase_order_id` FK -> `purchase_order`; `source_grn_number` (mandatory); `document_revision` (mandatory); `receipt_date`; `document_status`; `supersedes_grn_id` FK -> `goods_receipt_note` (nullable); `duplicate_of_grn_id` FK -> `goods_receipt_note` (nullable); `is_simulated`; `source_reference`; `recorded_at`; `recorded_by_user_id` FK -> `app_user` | Immutable GRN document header, one row per source document revision. Preserve the original supplier GRN number. A corrected document may reuse that number when the supplier does so; a new `document_revision` and `grn_id` distinguish it. Unique (`supplier_id`, `source_grn_number`, `document_revision`) preserves supplier-scoped identity and immutable history. Re-import of the same tuple is idempotently mapped to the existing row. A distinct duplicate may point to its canonical GRN and is never countable. |
| `warehouse_receipt_review` | `receipt_review_id` PK, `grn_id` FK, optional `related_grn_id` and `evidence_reference_id` FKs, `reviewed_by_user_id` FK, `review_revision`, `review_outcome`, `reason_code`, `request_id`, `reviewed_at`, `is_simulated` | [V14 decision history](#phase-710-warehouse-receipt-review-v14) for one GRN revision. |
| `goods_receipt_line` | `grn_line_id` PK; (`grn_id`, `purchase_order_id`) composite FK -> `goods_receipt_note`; (`po_line_id`, `purchase_order_id`) composite FK -> `purchase_order_line`; `received_quantity`; `line_status`; `source_line_reference` (nullable) | One or more product/PO-line receipt entries per GRN document. Composite FKs ensure the line's PO line belongs to the same PO as its GRN header. Receipt quantity is stored at line level. Source lines remain immutable. |
| `procurement_invoice` | `procurement_invoice_id` PK; `supplier_invoice_number`; (`purchase_order_id`, `supplier_id`) composite FK -> `purchase_order`; `invoice_date`; `invoice_amount` (nullable); `currency_code` (nullable); `source_reference`; `is_simulated`; `recorded_at` | Supplier's source request for payment. This is separate from the Invoice Review aggregate and has no review status. Candidate key (`procurement_invoice_id`, `purchase_order_id`) supports invoice-line consistency. |
| `procurement_invoice_line` | `procurement_invoice_line_id` PK; (`procurement_invoice_id`, `purchase_order_id`) composite FK -> `procurement_invoice`; (`po_line_id`, `purchase_order_id`) composite FK -> `purchase_order_line`; `invoiced_quantity`; `unit_price` (nullable); `line_amount` (nullable) | Invoice quantities by PO line. Composite FKs ensure the referenced PO line belongs to the same PO as the invoice header. |
| `inventory_snapshot` | `inventory_snapshot_id` PK, `product_id` FK -> `product`, `usable_quantity`, `unit_of_measure`, `snapshot_at`, `recorded_at`, `source_reference`, `is_simulated` | Inclusive production-eligible stock at observation time. |
| `production_requirement` | `production_requirement_id` PK; `po_line_id` FK -> `purchase_order_line`; `required_quantity`; `required_by`; `recorded_at`; `source_reference`; `is_simulated` | Production demand for deterministic impact analysis. The MVP does not assume missing inventory or inbound-supply data. |

GRN corrections preserve original source revisions. V14 records a Warehouse Manager’s decision and a corresponding audit event in one transaction. Evidence validity and source status remain independent. The [Phase 7.11 derived assessment](grn-validity-and-aggregation.md) uses V14 without new tables and holds unresolved documents for review without treating uncertainty as zero physical receipt.

### Incident Management

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `business_case` | `business_case_id` PK; `case_number` unique; `title`; `created_at`; `created_by_user_id` FK -> `app_user`; `status` | Groups related business issues without merging their lifecycles. One case can group multiple delivery incidents and invoice-review issues; the demo has one of each. |
| `delivery_incident` | `delivery_incident_id` PK; `business_case_id` FK -> `business_case`; `purchase_order_id` FK -> `purchase_order`; `po_line_id` (nullable; composite FK with `purchase_order_id` -> `purchase_order_line`); `incident_type`; `status`; `priority`; `detected_at`; `resolved_at` (nullable); `resolution_summary` (nullable) | Delivery issue lifecycle. The direct PO FK always applies; the composite PO-line FK ensures an optional line belongs to that PO. It is closed only after sufficient current valid GRN evidence. |

### Business Impact Analysis

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `impact_assessment` | `impact_assessment_id` PK; `delivery_incident_id` FK -> `delivery_incident`; `ordered_quantity`; `received_quantity`; `missing_quantity`; `production_required_quantity` (nullable); `potential_shortage_quantity` (nullable); `impact_status`; `assumption_text`; `calculated_at`; `calculated_by` | Stores deterministic inputs/results and assumptions. Missing required inventory or inbound-supply information yields unknown impact, not an assumed shortage. Preserve repeated assessments. |

### AI Investigation

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `investigation` | `investigation_id` PK; `delivery_incident_id` FK -> `delivery_incident`; `requested_by_user_id` FK -> `app_user`; `status`; `provider_reference` (nullable); `model_reference` (nullable); `started_at`; `completed_at` (nullable); `result_summary` (nullable); `uncertainty_summary` (nullable) | Records an AI-assisted investigation. Output is advisory and cannot authorize or perform business state transitions. |
| `investigation_finding` | `finding_id` PK; `investigation_id` FK -> `investigation`; `finding_text`; `finding_type`; `confidence` (nullable); `is_supported`; `created_at` | Finding or recommendation; must be traceable to evidence references. An investigation may have zero or more findings. |

### Evidence Management

[V13 deployment](phase-7-9-acceptance.md) on both databases added only the nine-column [evidence reference](evidence-management.md). All columns are required. Its generated ID is the only unique key. Two secondary indexes support incident history and typed source history. Eight checks enforce structural constraints. The only physical parent is `delivery_incident`, with RESTRICT on update and delete. The Business Case is reached through that incident. The finding association below remains logical until investigation findings exist.

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `evidence_reference` | `evidence_reference_id` PK; `delivery_incident_id` FK -> `delivery_incident`; `source_type`; `source_record_id`; `evidence_role`; `observed_at`; `source_label`; `is_simulated`; `validity_state` | Source-linked evidence pointer/snapshot metadata. `source_record_id` is a typed logical reference because source tables belong to different modules. Evidence meaning and validity are explicit; supplier confirmations and dispatch claims never prove receipt. |
| `finding_evidence_reference` | (`finding_id` PK/FK -> `investigation_finding`, `evidence_reference_id` PK/FK -> `evidence_reference`) | Join entity associating supported findings with source evidence. |

### Approval Management

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `invoice_review` | `invoice_review_id` PK; `business_case_id` FK -> `business_case`; `procurement_invoice_id` FK -> `procurement_invoice` (unique in MVP); `review_status`; `created_at`; `updated_at`; `closed_at` (nullable) | Separate aggregate from the procurement invoice source and the delivery incident. Initial status is `PENDING_REVIEW`. Delivery resolution does not change this state. |
| `approval_assignment` | `approval_assignment_id` PK; `invoice_review_id` FK -> `invoice_review`; `user_id` FK -> `app_user`; `permission_code`; `assigned_by_user_id` FK -> `app_user`; `assigned_at`; `valid_until` (nullable); `active` | Scoped eligibility for a specific Invoice Review. The acting user must also be active and hold the Authorized Finance User role. |
| `invoice_review_decision` | `invoice_review_decision_id` PK; `invoice_review_id` FK -> `invoice_review`; `actor_user_id` FK -> `app_user`; `from_status`; `to_status`; `decision_note` (nullable); `decided_at` | Append-oriented history of human state transitions. Allowed transitions are `PENDING_REVIEW` -> `UNDER_REVIEW`, `UNDER_REVIEW` -> `APPROVED`, and `UNDER_REVIEW` -> `REJECTED`. No direct approval/rejection from pending. |

### Coordination

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `coordination_item` | `coordination_item_id` PK; `delivery_incident_id` FK -> `delivery_incident`; `item_type`; `status`; `is_simulated`; `requested_by_user_id` FK -> `app_user` (nullable for system-created); `created_at`; `due_at` (nullable); `completed_at` (nullable); `summary`; `details` (nullable) | MVP internal follow-up, supplier clarification, or simulated supplier response. External actions are clearly simulated. |

### Resolution Verification

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `resolution_verification` | `resolution_verification_id` PK; `delivery_incident_id` FK -> `delivery_incident`; `result`; `checked_at`; `checked_by_actor_type`; `evidence_summary`; `decision_summary` | Retains verification attempts and source basis. A pass applies to delivery only, never invoice review. |

### Audit Management

| Entity | Attributes | Purpose and constraints |
|---|---|---|
| `audit_event` | `audit_event_id` PK; `business_case_id` FK -> `business_case` (nullable for non-case event); `actor_type`; `actor_user_id` FK -> `app_user` (nullable for system actor); `action_type`; `entity_type`; `entity_id`; `occurred_at`; `outcome`; `correlation_id`; `source_reference` (nullable); `details` (nullable) | Append-oriented record of material actions, decisions, AI result references, GRN correction/conflict decisions, coordination, verification, and recovery. Audit Management never updates business-owned tables. Historical user references remain valid because users are deactivated, not deleted. |

#### Phase 7.8 audit persistence

[V12](../../backend/resolveai-api/src/main/resources/db/migration/V12__create_audit_event_table.sql) adds one InnoDB table, `audit_event`, with utf8mb4_0900_ai_ci. Development and isolated MySQL [verification](phase-7-8-acceptance.md) confirmed 18 tables including Flyway history, 27 foreign keys and 80 enforced checks. V12 adds no data.

| Column | MySQL type | Null or generated behavior |
|---|---|---|
| audit_event_id | BIGINT UNSIGNED | PK AUTO_INCREMENT |
| business_case_id | BIGINT UNSIGNED | NULL allowed |
| actor_type | VARCHAR(20) | Required |
| actor_user_id | BIGINT UNSIGNED | NULL only for SYSTEM |
| action_type | VARCHAR(80) | Required |
| entity_type | VARCHAR(64) | Required |
| entity_id | BIGINT UNSIGNED | Required, positive logical target |
| occurred_at | DATETIME(3) | Required, DEFAULT CURRENT_TIMESTAMP(3) in UTC sessions |
| outcome | VARCHAR(20) | Required |
| correlation_id | VARCHAR(64) | Required, non-unique |
| source_reference | VARCHAR(255) | NULL allowed |
| details | TEXT | NULL allowed |

The two nullable FKs are `fk_audit_event_case` to `business_case(business_case_id)` and `fk_audit_event_actor` to `app_user(user_id)`, both RESTRICT on update and delete. Their respective indexes start with `business_case_id` and `actor_user_id`. The other two start with `(entity_type, entity_id)` and `correlation_id`. All four end with the two required columns `(occurred_at, audit_event_id)`. No nullable suffix is added to either FK index.

Eleven checks cover three positive reference IDs when present, exact USER/SYSTEM and SUCCESS/DENIED/FAILURE codes, actor consistency and five nonempty fields after SQL TRIM (action, entity type, correlation, optional source and optional details). The Java contract further controls vocabulary and canonical correlation UUIDs. A typed logical target has no polymorphic FK. The business owner verifies existence and scope. See [audit recording and verification](audit-management.md).

## Primary and foreign key definitions

- Every entity has a surrogate PK as listed. `user_role` and `finding_evidence_reference` use composite PKs to prevent duplicate associations.
- `purchase_order` has candidate key (`purchase_order_id`, `supplier_id`); `purchase_order_line` has candidate key (`po_line_id`, `purchase_order_id`); `goods_receipt_note` has candidate keys (`grn_id`, `purchase_order_id`) and (`grn_id`, `supplier_id`, `purchase_order_id`); `procurement_invoice` has candidate key (`procurement_invoice_id`, `purchase_order_id`). Each candidate key is declared in the entity description and supports the composite FKs listed below.
- In the eventual MySQL schema, every referenced composite candidate key must have an explicit matching UNIQUE constraint or index. Its columns must be in the same order as the referencing FK; a logical candidate-key declaration alone is not sufficient for physical FK integrity.
- `goods_receipt_note (purchase_order_id, supplier_id)` references the matching `purchase_order (purchase_order_id, supplier_id)`, ensuring a GRN supplier matches the PO supplier.
- `goods_receipt_note (supersedes_grn_id, supplier_id, purchase_order_id)` references `goods_receipt_note (grn_id, supplier_id, purchase_order_id)`. Thus a correction must be for the same supplier and PO. A unique constraint on non-null `supersedes_grn_id` permits at most one direct successor per original.
- `goods_receipt_note (duplicate_of_grn_id, supplier_id, purchase_order_id)` references the same document candidate key, keeping duplicate classification within the same supplier and PO. Duplicate rows remain immutable and are excluded from aggregation.
- `goods_receipt_line (grn_id, purchase_order_id)` references `goods_receipt_note (grn_id, purchase_order_id)`. `goods_receipt_line (po_line_id, purchase_order_id)` references `purchase_order_line (po_line_id, purchase_order_id)`. Both constraints ensure the line and header identify the same PO.
- `delivery_incident.purchase_order_id` directly references `purchase_order.purchase_order_id`. When `po_line_id` is non-null, the additional composite FK (`po_line_id`, `purchase_order_id`) references `purchase_order_line (po_line_id, purchase_order_id)`. For a PO-wide incident, the nullable line FK is absent while the direct PO FK remains valid.
- `procurement_invoice (purchase_order_id, supplier_id)` references `purchase_order (purchase_order_id, supplier_id)`. `procurement_invoice_line (procurement_invoice_id, purchase_order_id)` references `procurement_invoice (procurement_invoice_id, purchase_order_id)`, and `(po_line_id, purchase_order_id)` references `purchase_order_line (po_line_id, purchase_order_id)`. Column order matches in each referencing and referenced key.
- `source_record_id` in `evidence_reference` and `entity_id` in `audit_event` are typed logical references, not polymorphic database FKs. Their owning service validates them.
- `finding_evidence_reference` has FKs to its finding and evidence rows. The MVP service must additionally verify that the evidence's `delivery_incident_id` matches the incident reached through the finding's investigation before saving the association. This cross-path equality is not modeled as a composite database constraint in this draft.
- All historical user FKs use restrictive deletion behavior; deactivate users instead of deleting them.

## Relationship explanations

| Relationship | Cardinality | Meaning |
|---|---|---|
| `app_user` — `role` | Many-to-many through `user_role` | A user may have multiple assigned human roles. |
| `supplier` — `purchase_order` | One-to-many | Each PO has one supplier. |
| `product` — `purchase_order_line` | One-to-many | Each line references one product and retains its own snapshot. |
| `purchase_order` — `purchase_order_line` | One-to-many | A PO contains ordered product lines. |
| `supplier` — `supplier_confirmation` | One-to-many | Supplier identity is constrained through the order. |
| `purchase_order_line` — `supplier_confirmation` | One-to-many | Each statement uses its line's historical unit. |
| `supplier_confirmation` — `supplier_confirmation` | Optional one-to-one | A correction references one predecessor. Each statement has at most one direct successor. |
| `purchase_order` — `supplier_confirmation` | One-to-many | Multiple claims/commitments may be recorded; none counts as receipt. |
| `supplier` — `goods_receipt_note` | One-to-many | Source GRN numbers are unique within supplier scope. |
| `purchase_order` — `goods_receipt_note` | One-to-many | A PO can have multiple GRN documents. |
| `goods_receipt_note` — `goods_receipt_line` | One-to-many | A GRN document contains one or more product/PO-line receipt records. |
| `purchase_order_line` — `goods_receipt_line` | One-to-many | Multiple GRNs can accumulate against one PO line, e.g. 700 + 300. Composite FKs enforce the same PO at both ends. |
| `goods_receipt_note` — `goods_receipt_note` (supersession) | Each GRN may supersede zero or one previous GRN, and may be superseded by zero or one later GRN | The newer GRN's `supersedes_grn_id` points backward to the previous GRN. Each previous GRN can therefore have at most one direct successor. Chains are allowed but must be acyclic. |
| `goods_receipt_note` — `goods_receipt_note` (duplicate reference) | One canonical GRN to zero or many duplicate documents; each duplicate points to one canonical GRN | Duplicate references are separate from supersession. Duplicate documents never count as receipt. |
| `supplier` / `purchase_order` — `procurement_invoice` | One-to-many | Invoice source records remain Procurement-owned. |
| `procurement_invoice` — `procurement_invoice_line` | One-to-many | Invoice lines retain requested quantities independently of review state. |
| `purchase_order_line` — `procurement_invoice_line` | One-to-many | Each invoice line refers to a PO line from the same PO as its invoice. |
| `product` — `inventory_snapshot` | One-to-many | Independent observations, including simultaneous conflicting evidence. |
| `purchase_order_line` — `production_requirement` | One-to-many | Requirements feed deterministic impact analysis. Missing inventory/inbound data means impact is unknown. |
| `business_case` — `delivery_incident` | One-to-many | A case groups issues; incident lifecycle remains independent. |
| `business_case` — `invoice_review` | One-to-many | A case may group multiple invoice reviews; delivery closure does not resolve them. |
| `procurement_invoice` — `invoice_review` | One-to-zero/one in MVP | Review is a separate aggregate; one review issue per invoice in the MVP. |
| `delivery_incident` — `impact_assessment` | One-to-many | Retains calculation history and assumptions. |
| `delivery_incident` — `investigation` | One-to-many | An incident may have repeated investigations. |
| `investigation` — `investigation_finding` | One-to-zero/many | An investigation can complete with no findings or return multiple advisory findings. |
| `investigation_finding` — `evidence_reference` | Many-to-many through `finding_evidence_reference` | Findings cite source evidence; evidence can support multiple findings. |
| `delivery_incident` — `evidence_reference` | One-to-many | Evidence pointers/snapshots are collected for an incident. |
| `delivery_incident` — `coordination_item` | One-to-many | Internal and simulated follow-up items belong to an incident. |
| `delivery_incident` — `resolution_verification` | One-to-many | Verification attempts are retained; pass resolves delivery only. |
| `invoice_review` — `approval_assignment` | One-to-many | Assignments are scoped to a specific review. |
| `invoice_review` — `invoice_review_decision` | One-to-many | Append-oriented history of permitted transitions. |
| `business_case` — `audit_event` | One-to-many, nullable event case | Events can be queried on a case; event subject is also recorded as a typed logical reference. |

## Mermaid ER diagram

```mermaid
erDiagram
    APP_USER {
        bigint user_id PK
        string username UK
        string password_hash
        string display_name
        boolean active
        datetime created_at
        datetime updated_at
    }
    ROLE {
        bigint role_id PK
        string role_code UK
        string description
    }
    USER_ROLE {
        bigint user_id PK, FK
        bigint role_id PK, FK
        datetime assigned_at
        bigint assigned_by_user_id FK
    }
    SUPPLIER {
        bigint supplier_id PK
        string supplier_code UK
        string name
        boolean active
        boolean is_simulated
        datetime created_at
        datetime updated_at
    }
    PRODUCT {
        bigint product_id PK
        string product_code UK
        string description
        string unit_of_measure
        boolean active
        boolean is_simulated
        datetime created_at
        datetime updated_at
    }
    PURCHASE_ORDER {
        bigint purchase_order_id PK
        string po_number UK
        bigint supplier_id FK
        bigint created_by_user_id FK
        string status
        date ordered_at
        boolean is_simulated
        datetime created_at
    }
    PURCHASE_ORDER_LINE {
        bigint po_line_id PK
        bigint purchase_order_id FK
        int line_number
        bigint product_id FK
        string product_code
        string description
        decimal ordered_quantity
        string unit_of_measure
    }
    SUPPLIER_CONFIRMATION {
        bigint confirmation_id PK
        bigint purchase_order_id FK
        bigint supplier_id FK
        bigint po_line_id FK
        string supplier_reference
        int document_revision
        string confirmation_type
        decimal confirmed_quantity
        datetime promised_at
        datetime recorded_at
        string source_reference
        boolean is_simulated
        bigint supersedes_confirmation_id FK, UK
    }
    GOODS_RECEIPT_NOTE {
        bigint grn_id PK
        bigint supplier_id FK
        bigint purchase_order_id FK
        string source_grn_number
        int document_revision
        date receipt_date
        string document_status
        bigint supersedes_grn_id FK
        bigint duplicate_of_grn_id FK
        boolean is_simulated
        string source_reference
        datetime recorded_at
        bigint recorded_by_user_id FK
    }
    GOODS_RECEIPT_LINE {
        bigint grn_line_id PK
        bigint grn_id FK
        bigint purchase_order_id FK
        bigint po_line_id FK
        decimal received_quantity
        string line_status
        string source_line_reference
    }
    PROCUREMENT_INVOICE {
        bigint procurement_invoice_id PK
        string supplier_invoice_number
        bigint supplier_id FK
        bigint purchase_order_id FK
        date invoice_date
        decimal invoice_amount
        string currency_code
        string source_reference
        boolean is_simulated
        datetime recorded_at
    }
    PROCUREMENT_INVOICE_LINE {
        bigint procurement_invoice_line_id PK
        bigint procurement_invoice_id FK
        bigint purchase_order_id FK
        bigint po_line_id FK
        decimal invoiced_quantity
        decimal unit_price
        decimal line_amount
    }
    INVENTORY_SNAPSHOT {
        bigint inventory_snapshot_id PK
        bigint product_id FK
        decimal usable_quantity
        string unit_of_measure
        datetime snapshot_at
        datetime recorded_at
        string source_reference
        boolean is_simulated
    }
    PRODUCTION_REQUIREMENT {
        bigint production_requirement_id PK
        bigint po_line_id FK
        decimal required_quantity
        datetime required_by
        datetime recorded_at
        string source_reference
        boolean is_simulated
    }
    BUSINESS_CASE {
        bigint business_case_id PK
        string case_number UK
        string title
        string status
        datetime created_at
        bigint created_by_user_id FK
    }
    DELIVERY_INCIDENT {
        bigint delivery_incident_id PK
        bigint business_case_id FK
        bigint purchase_order_id FK
        bigint po_line_id FK
        string incident_type
        string status
        string priority
        datetime detected_at
        datetime resolved_at
        text resolution_summary
    }
    IMPACT_ASSESSMENT {
        bigint impact_assessment_id PK
        bigint delivery_incident_id FK
        decimal ordered_quantity
        decimal received_quantity
        decimal missing_quantity
        decimal production_required_quantity
        decimal potential_shortage_quantity
        string impact_status
        text assumption_text
        datetime calculated_at
        string calculated_by
    }
    INVESTIGATION {
        bigint investigation_id PK
        bigint delivery_incident_id FK
        bigint requested_by_user_id FK
        string status
        string provider_reference
        string model_reference
        datetime started_at
        datetime completed_at
        text result_summary
        text uncertainty_summary
    }
    INVESTIGATION_FINDING {
        bigint finding_id PK
        bigint investigation_id FK
        string finding_type
        text finding_text
        boolean is_supported
        decimal confidence
        datetime created_at
    }
    WAREHOUSE_RECEIPT_REVIEW {
        bigint receipt_review_id PK
        bigint grn_id FK
        bigint related_grn_id FK
        bigint evidence_reference_id FK
        bigint reviewed_by_user_id FK
        int review_revision
        varchar review_outcome
        varchar reason_code
        char request_id UK
        datetime reviewed_at
        boolean is_simulated
    }
    EVIDENCE_REFERENCE {
        bigint evidence_reference_id PK
        bigint delivery_incident_id FK
        string source_type
        string source_record_id
        string evidence_role
        datetime observed_at
        string source_label
        string validity_state
        boolean is_simulated
    }
    FINDING_EVIDENCE_REFERENCE {
        bigint finding_id PK, FK
        bigint evidence_reference_id PK, FK
    }
    COORDINATION_ITEM {
        bigint coordination_item_id PK
        bigint delivery_incident_id FK
        string item_type
        string status
        boolean is_simulated
        bigint requested_by_user_id FK
        datetime created_at
        datetime due_at
        datetime completed_at
        string summary
        text details
    }
    RESOLUTION_VERIFICATION {
        bigint resolution_verification_id PK
        bigint delivery_incident_id FK
        string result
        datetime checked_at
        string checked_by_actor_type
        text evidence_summary
        text decision_summary
    }
    INVOICE_REVIEW {
        bigint invoice_review_id PK
        bigint business_case_id FK
        bigint procurement_invoice_id FK, UK
        string review_status
        datetime created_at
        datetime updated_at
        datetime closed_at
    }
    APPROVAL_ASSIGNMENT {
        bigint approval_assignment_id PK
        bigint invoice_review_id FK
        bigint user_id FK
        string permission_code
        bigint assigned_by_user_id FK
        datetime assigned_at
        datetime valid_until
        boolean active
    }
    INVOICE_REVIEW_DECISION {
        bigint invoice_review_decision_id PK
        bigint invoice_review_id FK
        bigint actor_user_id FK
        string from_status
        string to_status
        text decision_note
        datetime decided_at
    }
    AUDIT_EVENT {
        bigint audit_event_id PK
        bigint business_case_id FK
        bigint actor_user_id FK
        string actor_type
        string action_type
        string entity_type
        bigint entity_id
        datetime occurred_at
        string outcome
        string correlation_id
        string source_reference
        text details
    }

    APP_USER ||--o{ USER_ROLE : assigned
    ROLE ||--o{ USER_ROLE : includes
    APP_USER o|--o{ USER_ROLE : assigns
    APP_USER ||--o{ PURCHASE_ORDER : creates
    SUPPLIER ||--o{ PURCHASE_ORDER : supplies
    PRODUCT ||--o{ PURCHASE_ORDER_LINE : identifies
    PURCHASE_ORDER ||--|{ PURCHASE_ORDER_LINE : contains
    PURCHASE_ORDER ||--o{ SUPPLIER_CONFIRMATION : receives
    SUPPLIER ||--o{ SUPPLIER_CONFIRMATION : states
    PURCHASE_ORDER_LINE ||--o{ SUPPLIER_CONFIRMATION : concerns
    SUPPLIER_CONFIRMATION |o--o| SUPPLIER_CONFIRMATION : supersedes
    SUPPLIER ||--o{ GOODS_RECEIPT_NOTE : identified_by
    PURCHASE_ORDER ||--o{ GOODS_RECEIPT_NOTE : receipt_for
    GOODS_RECEIPT_NOTE ||--|{ GOODS_RECEIPT_LINE : contains
    PURCHASE_ORDER_LINE ||--o{ GOODS_RECEIPT_LINE : received_against
    GOODS_RECEIPT_NOTE o|--o| GOODS_RECEIPT_NOTE : newer_supersedes_previous
    GOODS_RECEIPT_NOTE |o--o{ GOODS_RECEIPT_NOTE : canonical_for_duplicates
    APP_USER ||--o{ GOODS_RECEIPT_NOTE : records
    GOODS_RECEIPT_NOTE ||--o{ WAREHOUSE_RECEIPT_REVIEW : assessed_in
    GOODS_RECEIPT_NOTE o|--o{ WAREHOUSE_RECEIPT_REVIEW : related_document
    EVIDENCE_REFERENCE o|--o{ WAREHOUSE_RECEIPT_REVIEW : optional_context
    APP_USER ||--o{ WAREHOUSE_RECEIPT_REVIEW : reviews
    SUPPLIER ||--o{ PROCUREMENT_INVOICE : issues
    PURCHASE_ORDER ||--o{ PROCUREMENT_INVOICE : referenced_by
    PROCUREMENT_INVOICE ||--|{ PROCUREMENT_INVOICE_LINE : contains
    PURCHASE_ORDER_LINE ||--o{ PROCUREMENT_INVOICE_LINE : billed_against
    PRODUCT ||--o{ INVENTORY_SNAPSHOT : observed_in
    PURCHASE_ORDER_LINE ||--o{ PRODUCTION_REQUIREMENT : required_for
    APP_USER ||--o{ BUSINESS_CASE : creates
    APP_USER ||--o{ INVESTIGATION : requests
    APP_USER o|--o{ COORDINATION_ITEM : requests
    BUSINESS_CASE ||--o{ DELIVERY_INCIDENT : groups
    BUSINESS_CASE ||--o{ INVOICE_REVIEW : groups
    PURCHASE_ORDER ||--o{ DELIVERY_INCIDENT : concerns
    PURCHASE_ORDER_LINE o|--o{ DELIVERY_INCIDENT : concerns
    DELIVERY_INCIDENT ||--o{ IMPACT_ASSESSMENT : assesses
    DELIVERY_INCIDENT ||--o{ INVESTIGATION : investigates
    INVESTIGATION ||--o{ INVESTIGATION_FINDING : produces
    DELIVERY_INCIDENT ||--o{ EVIDENCE_REFERENCE : gathers
    INVESTIGATION_FINDING ||--o{ FINDING_EVIDENCE_REFERENCE : cites
    EVIDENCE_REFERENCE ||--o{ FINDING_EVIDENCE_REFERENCE : supports
    DELIVERY_INCIDENT ||--o{ COORDINATION_ITEM : coordinates
    DELIVERY_INCIDENT ||--o{ RESOLUTION_VERIFICATION : verifies
    PROCUREMENT_INVOICE ||--o| INVOICE_REVIEW : reviewed_by
    INVOICE_REVIEW ||--o{ APPROVAL_ASSIGNMENT : assigns
    APP_USER ||--o{ APPROVAL_ASSIGNMENT : eligible_user
    APP_USER ||--o{ APPROVAL_ASSIGNMENT : assigns
    INVOICE_REVIEW ||--o{ INVOICE_REVIEW_DECISION : records
    APP_USER ||--o{ INVOICE_REVIEW_DECISION : decides
    BUSINESS_CASE o|--o{ AUDIT_EVENT : timelines
    APP_USER o|--o{ AUDIT_EVENT : performs
```

Composite FKs described above are not fully expressed by Mermaid ER syntax. They are required logical constraints. `evidence_reference.source_record_id` and `audit_event.entity_id` are typed references rather than database FKs.

## Important database constraints

### Phase 7.1 procurement masters

V3 creates only `supplier` and `product`, without seed data or a direct relationship. All columns are required. Each table uses InnoDB and `utf8mb4_0900_ai_ci`. The auto-increment primary keys use `BIGINT UNSIGNED`. Java supports generated IDs from 1 through 9,223,372,036,854,775,807.

- Unique codes use `VARCHAR(50)`. The collation ignores case and accents for uniqueness. Inactive records retain their codes.
- Supplier name uses `VARCHAR(150)`. Product description and unit use `VARCHAR(255)` and `VARCHAR(30)`. Named checks reject empty or space-only text and restrict both required boolean flags to 0 or 1.
- UTC writer sessions supply database time for `created_at` and `updated_at` using `DATETIME(3)`. MySQL refreshes `updated_at` on changes.
- Future purchase order creation must check both masters are active and enforce simulation compatibility. Deactivation preserves history. Master changes must never rewrite purchase order evidence.

### Phase 7.2 purchase order persistence

V4 defines two InnoDB tables with `utf8mb4_0900_ai_ci`. All columns are required. Both primary keys are auto-increment `BIGINT UNSIGNED` values mapped to Java `Long`. All four foreign keys use `ON DELETE RESTRICT` and `ON UPDATE RESTRICT`.

| Table | Physical contract |
|---|---|
| `purchase_order` | `purchase_order_id` PK, globally unique `po_number VARCHAR(50)`, `supplier_id` and `created_by_user_id` unsigned BIGINT references, `status VARCHAR(30)` restricted to exact `OPEN`, `ordered_at DATE`, explicit `is_simulated BOOLEAN`, database-generated UTC `created_at DATETIME(3)`. |
| `purchase_order_line` | `po_line_id` PK, `purchase_order_id` and `product_id` unsigned BIGINT references, positive `line_number INT`, `product_code VARCHAR(50)`, `description VARCHAR(255)`, positive `ordered_quantity DECIMAL(19,4)`, `unit_of_measure VARCHAR(30)`. |

The unique index on `(purchase_order_id, line_number)` also supports ascending line retrieval. Separate indexes cover supplier, creator and product lookup. V4 declares unique keys `(purchase_order_id, supplier_id)` and `(po_line_id, purchase_order_id)` in exactly that order for future composite foreign keys. Future child tables must declare those foreign keys to enforce matching pairs.

Code and snapshot text checks reject empty and space-only values. Foreign keys guarantee existence. Activity, simulation compatibility and snapshot agreement across tables require application checks. The line inherits its order's simulation context.

Use `DECIMAL(19,4)` and Java `BigDecimal` for compatible future procurement quantities. The positive representable range is 0.0001 through 999999999999999.9999. Reject values requiring rounding before writing because MySQL can round extra fractional digits during conversion. Unit-specific restrictions remain open.

### Phase 7.3 supplier confirmation evidence

V5 creates a single InnoDB `supplier_confirmation` table with `utf8mb4_0900_ai_ci` and no seed data. All IDs are `BIGINT UNSIGNED`. Only the promise and predecessor are nullable.

- `confirmation_id` is generated by auto-increment. The unique document key is `(supplier_id, supplier_reference, document_revision, po_line_id)`. A document can cover multiple lines. `document_revision` is a positive INT.
- `supplier_reference VARCHAR(100)` identifies the supplier document. `source_reference VARCHAR(255)` locates supporting evidence. Both are required, trimmed and case-preserving. The collation ignores case and accents, so a matching key can require manual review. Neither a key match nor an equal source locator establishes identical content.
- `confirmation_type VARCHAR(30)` permits only the exact values `DELIVERY_CLAIM` and `DELIVERY_COMMITMENT`. The former permits zero, including an explicit statement of no delivery. The latter requires a positive quantity and a promise. Both permit quantities above the order. `confirmed_quantity DECIMAL(19,4)` uses the line's immutable unit. A statement has no additive receipt semantics.
- `promised_at DATETIME(3)` holds a supplied UTC promise. `recorded_at DATETIME(3)` is generated at insert by the UTC database session. `is_simulated BOOLEAN` must match the order in the entity and ingestion service.
- Indexed restrictive foreign keys reference V4's `purchase_order(purchase_order_id, supplier_id)` and `purchase_order_line(po_line_id, purchase_order_id)`. The supplier is therefore constrained through the order.
- The indexed self-reference `(supersedes_confirmation_id, po_line_id, purchase_order_id)` targets the unique key `(confirmation_id, po_line_id, purchase_order_id)`. A unique predecessor ID prevents two direct successors. All three foreign keys restrict update and delete. Exact reference, matching type and increasing revision are cross-row rules enforced in Java.

### Phase 7.4 warehouse receipt persistence

V6 creates only the two immutable source tables below using InnoDB and `utf8mb4_0900_ai_ci`. All IDs use `BIGINT UNSIGNED` with Java `Long`. Both primary keys are auto-incremented. Only the two header links and the source line reference are nullable.

| Table | Physical contract |
|---|---|
| `goods_receipt_note` | `grn_id` PK, `supplier_id`, `purchase_order_id`, `source_grn_number VARCHAR(100)`, positive `document_revision INT`, `receipt_date DATE`, `document_status VARCHAR(30)`, `supersedes_grn_id`, `duplicate_of_grn_id`, `is_simulated BOOLEAN`, `source_reference VARCHAR(255)`, database-generated UTC `recorded_at DATETIME(3)`, `recorded_by_user_id` FK to `app_user`. |
| `goods_receipt_line` | `grn_line_id` PK, `grn_id`, `purchase_order_id`, `po_line_id`, `received_quantity DECIMAL(19,4)`, `line_status VARCHAR(30)`, `source_line_reference VARCHAR(100)`. |

- Both statuses accept exactly `ACCEPTED`, `POSTED`, `CANCELLED`, `REVERSED` or `REJECTED` with binary comparisons. The first two line statuses require positive quantities. The other three allow zero or positive quantities. Nonzero source values on excluded records do not establish receipt eligibility. Java rejects excess precision before MySQL can round. There is no order-quantity cap.
- Preserve the historical product identity, description and unit through the referenced PO line. No current master lookup or active-master condition redefines historical receipt evidence.
- V6 declares both composite candidate keys in the order specified above. It indexes all six restrictive foreign keys. The two self-references use InnoDB's default restrictive behavior so the exclusivity check needs no explicit referential actions on its columns. A second check prevents a REJECTED document from occupying the unique successor slot. Rejected source records can be stored independently. Self-link and chain validation belong in Procurement, outside checks on generated IDs.
- V7 adds enforced checks `chk_grn_supersedes_positive` and `chk_grn_duplicate_positive`. Each optional GRN link must be NULL or strictly positive. The [MySQL 26.7.0 diagnostic](grn-zero-reference-investigation.md) observed two zero-valued orphan references with foreign-key checking enabled. The new checks apply to the referencing columns only, leaving the V6 composite foreign keys, generated ID, indexes and nullable relationships intact. Positive IDs alone cannot establish existence, canonical status or acyclic history.
- Source identifiers preserve case and internal characters after trimming. Under the case- and accent-insensitive collation a matching identity is only a candidate for re-import. Compare the complete source and line evidence before treating a re-import as identical. Conflicting payloads require review.
- Multiple physical lines may refer to the same PO line. The optional source line locator is not a unique key. Retrieval by generated line ID gives deterministic storage order, not a source sequence. Future ingestion must distinguish independent physical entries from repeated imports using the document and original line evidence. Hold ambiguous repeated references for review before counting.

### Phase 7.5 supplier invoice evidence

V8 uses generated unsigned BIGINT identifiers and restrictive composite FKs in the order specified above. The header uniquely indexes `(procurement_invoice_id, purchase_order_id)`. Other indexes support each FK, supplier/number and supplier/source searches. Neither external reference is unique. The required supplier number (100 characters) and source reference (255) retain case and internal characters after trimming. Searches use the case- and accent-insensitive database collation and can return multiple candidates.

The required `invoice_date` is a source DATE with no chronology rule relative to orders or receipts. MySQL generates the UTC `recorded_at` DATETIME(3). An explicit boolean identifies simulation. The entity checks agreement with the PO and positive persisted target IDs. Invoice lines use their header's order and reference the immutable PO-line snapshot.

V8 requires positive DECIMAL(19,4) billed quantities. Optional invoice and line amounts are DECIMAL(19,4), and optional unit prices are DECIMAL(19,6). Monetary values must be nonnegative. Java rejects inexact inputs before SQL conversion. MySQL checks stored values and cannot reconstruct precision lost by a direct SQL writer. A header amount requires currency in both layers. The entity enforces the cross-table currency requirement for either line value. Currency alone is permitted. Java uppercases ASCII letters with Locale.ROOT and the SQL CHECK verifies three uppercase ASCII bytes independently of collation. This validates format only.

### Phase 7.6 inventory and production requirements

V9 preserves immutable Procurement observations with generated unsigned BIGINT IDs. Each required positive FK references one primary key with restrictive updates and deletes. The only unique keys are the primary keys. Both tables index the parent with simulation context, business time and ID, plus the parent with source reference. Source references are required, nonblank and repeatable (255 characters). The explicit simulation flag must be 0 or 1 and constructors check the parent context.

Inventory uses nonnegative DECIMAL(19,4) and stores its historical unit (30 characters). Requirements use positive DECIMAL(19,4) and inherit product and unit from the immutable PO line. Demand may exceed the order. Java checks exact representability before SQL conversion. Source observation times and production deadlines require explicit offsets and exact milliseconds, normalized to UTC DATETIME(3). MySQL independently generates UTC recorded_at at insertion. Master deactivation preserves history.

### Procurement and GRN integrity

- One `goods_receipt_note` row represents one GRN document; each document has one or more `goods_receipt_line` rows. A GRN document may contain multiple PO-line products.
- GRN document identity is (`supplier_id`, `source_grn_number`, `document_revision`). `source_grn_number` and `document_revision` are mandatory. Enforce NOT NULL and unique (`supplier_id`, `source_grn_number`, `document_revision`); NULL cannot bypass supplier-scoped identity. Re-import of the same tuple resolves idempotently to the existing GRN document and does not insert another countable receipt. An ambiguous re-import must not automatically receive a new revision; send unclear cases for manual review.
- A GRN line's `po_line_id` must belong to the same PO identified by its GRN header. Enforce this with composite candidate keys and composite FKs. Apply the same pair-consistency rule to invoice lines and delivery incidents.
- A correction is a new immutable GRN header. Its `supersedes_grn_id` points to zero or one previous header; any header may be superseded by zero or one later header. It must have the same supplier and PO as the previous header. `supersedes_grn_id` is unique when non-null, so one original has at most one direct successor. A correction chain may have multiple revisions but must remain acyclic.
- Preserve the supplier's original GRN source number. A corrected document may reuse that number; store it as a new immutable row with a distinct `document_revision` and `grn_id`. Supplier-scoped identity and uniqueness are on (`supplier_id`, `source_grn_number`, `document_revision`), not the source number alone. Re-importing the same tuple maps to the existing row; a later correction is a separate revision. Never auto-increment the revision for an ambiguous re-import; require manual review to distinguish correction from duplicate delivery of the same source document.
- A distinct duplicate source row may point to its canonical document using `duplicate_of_grn_id`, constrained to the same supplier and PO. Re-importing the same supplier/source-number/revision tuple is idempotently mapped to the existing record and must not create another countable row.
- A GRN cannot be classified as both duplicate and correction: `supersedes_grn_id` and `duplicate_of_grn_id` must not both be non-null.
- A correction must be recorded after the superseded source row. Enforce chronology and reject supersession cycles in Procurement before insert; source fields remain immutable.
- Reject supersession cycles. Because MySQL FK/unique constraints alone cannot generally enforce arbitrary acyclic chains, validate the proposed parent chain in Procurement's transaction before insert; retain the unique successor constraint as the database guard against branching.
- GRN document states are interpreted as follows: accepted or posted current documents are potentially eligible; duplicate, superseded, cancelled, reversed, rejected, and unresolved-conflict documents are ineligible and contribute zero. Only valid receipt lines under eligible documents contribute quantity. Only an effective authorized replacement excludes its predecessor. A rejected or failed correction attempt leaves prior valid evidence intact. Authorized cancellations and reversals can exclude a receipt without contributing quantity.
- Conflicting GRNs remain excluded until a Warehouse Manager records a manual resolution. The source record remains unchanged; record the decision and source references in the append-oriented audit history.
- GRN source headers and lines are immutable after insertion. Corrections add records; they do not overwrite or delete source records.
- Supplier confirmations and dispatch evidence never count as warehouse receipt.

### Phase 7.7 Incident Management persistence

V10 preserves the six Business Case and ten Delivery Incident attributes above. Both use generated unsigned BIGINT keys with positive Java Long references. All four foreign keys restrict update and delete. The direct PO key must apply even when the line is null. MySQL 26.7.0 accepted missing positive orders under V10. V11 corrected the supporting index and verified enforcement for this case. The optional composite key uses V4's exact `(po_line_id, purchase_order_id)` order. Deactivation preserves creator and procurement history.

Case numbers are stable, globally unique VARCHAR(50) values. Strip surrounding whitespace and uppercase with Locale.ROOT before measuring length. MySQL utf8mb4_0900_ai_ci treats case and accent variants as equal for uniqueness. Java normalization does not define database identity. The required title preserves case (255 characters). Cases support only OPEN. The creator is a mandatory human user. MySQL supplies created_at and detected_at as UTC DATETIME(3) on insertion. Detection time records first persistence by ResolveAI, independent of external events.

Use case-sensitive VARCHAR checks for PARTIAL_DELIVERY, OPEN or RESOLVED incident status and UNASSESSED, LOW, MEDIUM or HIGH priority. New incidents are OPEN and UNASSESSED with null resolution fields. RESOLVED requires a nonblank summary and a UTC resolution time at or after detection. These checks establish structural consistency only. Non-unique lookups preserve multiple candidates and historical occurrences. No assignment, recurrence, reopening or automatic case closure is defined.

#### Verified V11 relationship indexes

| Foreign key | Child columns in index order | Parent key |
|---|---|---|
| `fk_business_case_creator` | `created_by_user_id` | `app_user(user_id)` |
| `fk_delivery_incident_case` | `business_case_id` (leading column) | `business_case(business_case_id)` |
| `fk_delivery_incident_order` | `purchase_order_id` alone | `purchase_order(purchase_order_id)` |
| `fk_delivery_incident_line_order` | `po_line_id, purchase_order_id` | `purchase_order_line(po_line_id, purchase_order_id)` |

V11 replaces `idx_delivery_incident_order_scope` with `idx_delivery_incident_order` and retains `idx_delivery_incident_line_order`. The two tables have 16 columns, two primary keys, four restrictive foreign keys, 12 enforced checks, six non-unique secondary indexes and one unique case-number index. Only the optional line scope may omit its parent match. See the [V10 reproduction and V11 regression results](incident-order-fk-investigation.md).

### Business Case and lifecycle integrity

- `delivery_incident.business_case_id` and `invoice_review.business_case_id` are separate FKs. Closing a delivery incident must not update Invoice Review state.
- Invoice Review state is limited to `PENDING_REVIEW`, `UNDER_REVIEW`, `APPROVED`, `REJECTED`; only `PENDING_REVIEW` -> `UNDER_REVIEW`, `UNDER_REVIEW` -> `APPROVED`, and `UNDER_REVIEW` -> `REJECTED` are allowed. Direct approval/rejection from pending is forbidden.
- Each transition requires an active user holding Authorized Finance User role and an active, unexpired `approval_assignment` for that exact `invoice_review_id`. The assignment alone is not a role. AI/system actors cannot create decisions or change status.
- A successful delivery verification requires enough current, valid GRN-line quantity for the relevant PO line. It resolves delivery only, never Invoice Review.

### Impact, AI, authorization, and audit integrity

- Impact calculations are deterministic and retain inputs/assumptions. Missing required inventory or inbound-supply information yields unknown impact. The demo's 200-unit shortage is conditional on zero other usable inventory and no other inbound supply.
- Investigation findings are advisory and cite evidence references. AI cannot authorize actions or change business state.
- User roles are explicitly assigned; users may hold more than one. Historical actor FKs remain valid through deactivation rather than deletion.
- `audit_event` and `invoice_review_decision` are append-oriented. Critical business changes and mandatory audit records commit in one MySQL transaction started and controlled by the module owning the state transition. Audit Management joins through its service interface and never changes business-owned tables; audit failure rolls back the transition.
- Do not store plaintext passwords, JWTs, API keys, or unnecessary raw document contents.

## Open design questions

1. Which database versions beyond the verified MySQL 26.7.0 environment will be supported? See the phase-specific physical definitions and migration history for the implemented conventions.
2. Should a Business Case issue belong to exactly one Business Case (as modeled), or may an issue be linked to multiple cases later?
3. Should `source_type` plus `source_record_id` remain service-validated logical references, or is stronger source-reference integrity required for the MVP?
4. What retention and access rules apply to audit events and immutable procurement source records?
5. Which stable source identity, revision and allocation rules will distinguish independent demand from corrections to immutable production observations?
6. Which authorized review process will establish an explicit `document_revision` if the supplier omits it? The identity and idempotency rule must still distinguish a true correction from a repeated import.


## Phase 7.10 Warehouse receipt review (V14)

One goods_receipt_note has zero or more warehouse_receipt_review decisions. Each decision has one reviewer (app_user), optionally another GRN and optionally an evidence_reference. All four single-column keys restrict both update and delete. The optional observation indirectly identifies an incident. Operational linking remains disabled.

| Column | MySQL type | Contract |
|---|---|---|
| receipt_review_id | BIGINT UNSIGNED | Generated PK |
| grn_id | BIGINT UNSIGNED | Required GRN |
| related_grn_id | BIGINT UNSIGNED | Nullable distinct GRN |
| evidence_reference_id | BIGINT UNSIGNED | Nullable observation |
| reviewed_by_user_id | BIGINT UNSIGNED | Required reviewer |
| review_revision | INT | Positive per-document sequence |
| review_outcome | VARCHAR(40) | Required exact code |
| reason_code | VARCHAR(50) | Required compatible code |
| request_id | CHAR(36) ASCII ascii_bin | Required canonical lowercase non-nil UUID |
| reviewed_at | DATETIME(3) | Required UTC CURRENT_TIMESTAMP(3) |
| is_simulated | BOOLEAN | Required source context |

Unique (grn_id, review_revision) and (request_id). Secondary indexes (related_grn_id), (evidence_reference_id), (reviewed_by_user_id, reviewed_at, receipt_review_id). No unrelated nullable suffix supports a parent FK. Twelve checks cover four positive references, revision, distinct documents, outcome, reason, pairing, related scope, boolean and UUID. See [decision rules](warehouse-receipt-review.md). The [V14 migration](../../backend/resolveai-api/src/main/resources/db/migration/V14__create_warehouse_receipt_review_table.sql) added this table without seed rows. Both databases passed verification with 20 tables including Flyway history, 32 FKs and 100 enforced checks.
