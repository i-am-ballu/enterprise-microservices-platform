# Phase 7.9 — Evidence Management persistence

[V13](../../backend/resolveai-api/src/main/resources/db/migration/V13__create_evidence_reference_table.sql) passed isolated and development verification on MySQL 26.7.0. At V13 both databases had 19 tables including Flyway history, 28 foreign keys and 88 enforced checks. V13 added no seed rows. See [Phase 7.9 acceptance](phase-7-9-acceptance.md) for the test inventory, deployment and preservation evidence.

## Observation contract

All nine columns are required. The generated unsigned BIGINT identity is the only unique key. The positive unsigned BIGINT incident ID references delivery_incident with RESTRICT on update and delete. The case is reached through that incident. Incident history uses (delivery_incident_id, observed_at, evidence_reference_id), with no nullable suffix. The second index begins with (source_type, source_record_id) followed by that same history tuple.

The VARCHAR(100) logical source ID is a canonical ASCII decimal from 1 through 9223372036854775807. Java and SQL reject noncanonical strings. SQL checks characters and uses equal-width binary ordering for the 19-digit upper bound without numeric coercion. External identifiers need a reviewed policy change. The source label (VARCHAR(255)) is trimmed, case-preserving display metadata. Use trusted, minimized identifiers without credentials, tokens or raw payloads.

Source type and role use exact VARCHAR(40) codes.

| Source | Role |
|---|---|
| PURCHASE_ORDER | ORDER_CONTEXT |
| PURCHASE_ORDER_LINE | ORDERED_QUANTITY |
| SUPPLIER_CONFIRMATION | SUPPLIER_DELIVERY_CLAIM or SUPPLIER_DELIVERY_COMMITMENT |
| GOODS_RECEIPT_NOTE | RECEIPT_CONTEXT |
| GOODS_RECEIPT_LINE | WAREHOUSE_RECEIPT |
| PROCUREMENT_INVOICE | INVOICE_CLAIM |
| PROCUREMENT_INVOICE_LINE | INVOICE_CLAIM |
| INVENTORY_SNAPSHOT | USABLE_INVENTORY |
| PRODUCTION_REQUIREMENT | PRODUCTION_DEMAND |

Validity (VARCHAR(30)) is an explicit assessment at observation time. Allowed codes are UNASSESSED, VALID, INVALID, DUPLICATE, SUPERSEDED, CONFLICTING, INSUFFICIENT. VALID applies only to that role. Claims, commitments and invoices cannot prove receipt. Missing sources are future result gaps, never invented IDs. Unknown supply cannot establish zero. Never add GRNs again to inclusive inventory.

## History and trust

The internal repository requires an existing writable Spring transaction for append. Preserve every observation, including conflicting ties and repeated sources. No retry identity, automatic supersession, aggregation or latest-wins rule exists. UTC DATETIME(3) observed_at is database persistence time, independent of source effective time. Hibernate extracts LocalDateTime directly. Inclusive knowledge cutoffs accept exact millisecond UTC values. Pages are zero-based with 1–100 rows ordered by observed_at then ID. This is neither commit order nor assessment precedence. Concurrent inserts can shift offset pages.

Immutable mappings cannot prevent privileged SQL changes. A reference preserves identity and metadata without freezing the payload. Procurement must retain original records and corrections. Use historical PO-line units and product snapshots. Revalidate source existence, revision, actual meaning, authorization, supplier, order and optional line scope through owning interfaces before operational association. Explicit is_simulated alone proves no provenance. Verify it against the incident PO and source, including inventory scope and timing. Preserve previous classifications when adding later assessments. Durable conflict review, correction authority, deduplication and eligibility remain unresolved.

There is no operational writer, reader API, automatic incident resolution, approval or AI integration. Future owners must append mandatory audit events in the same transaction after catalog approval. Audit records actions separately from evidence. Defer finding_evidence_reference until investigation findings exist and check both paths reach the same incident. Future AI consumers receive minimized authorized evidence with verified citations and explicit uncertainty.

## Verification boundary

The isolated tests exercised invalid incident inserts and updates, restrictive parent key updates, transaction rollback and timestamp readback. The FK declares DELETE RESTRICT. No physical evidence-parent delete was attempted. For synthetic identifier probes, keep the entire UNION dataset in utf8mb4, including control characters built with `CHAR(... USING utf8mb4)`. See the [probe investigation](phase-7-9-acceptance.md#sql-compatibility-investigation).

## Warehouse review boundary

[V14](phase-7-10-acceptance.md) added an optional restrictive FK from a [warehouse review](warehouse-receipt-review.md) to an observation. The recorder rejects non-null associations pending trusted orchestration validating incident scope, underlying GRN revision, evidence meaning and simulation provenance. Pre-incident review requires no observation. No validity is overwritten or inferred from the decision. A direct JDBC fixture demonstrated that a referenced observation cannot be deleted. No operational review command creates this link. Source existence, revision, scope and trusted provenance still need an owning workflow. A reference does not freeze the source payload.

## Receipt assessment boundary

The [Phase 7.11 Procurement calculation](grn-validity-and-aggregation.md) leaves observations and validity classifications untouched. It neither infers eligibility from an evidence reference nor establishes current incident validity. Operational evidence-linked reviews still require trusted scope validation.

## Phase 7.13 delivery creation

[Incident creation](audited-delivery-incident-creation.md) now uses an internal mandatory writer for Procurement-validated PO, line, claim and contributing receipt observations. The historical Phase 7.9 persistence-only boundary above remains applicable to other workflows. Correlation is atomic with creation and audit. Source IDs preserve membership without copying payloads or granting access to unrelated evidence.
