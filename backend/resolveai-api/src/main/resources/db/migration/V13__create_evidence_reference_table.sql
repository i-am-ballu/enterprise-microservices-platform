CREATE TABLE evidence_reference (
    evidence_reference_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    delivery_incident_id BIGINT UNSIGNED NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    source_record_id VARCHAR(100) NOT NULL,
    evidence_role VARCHAR(40) NOT NULL,
    observed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    source_label VARCHAR(255) NOT NULL,
    is_simulated BOOLEAN NOT NULL,
    validity_state VARCHAR(30) NOT NULL,
    PRIMARY KEY (evidence_reference_id),
    KEY idx_evidence_reference_incident_time (delivery_incident_id, observed_at, evidence_reference_id),
    KEY idx_evidence_reference_source (source_type, source_record_id, delivery_incident_id,
        observed_at, evidence_reference_id),
    CONSTRAINT fk_evidence_reference_incident FOREIGN KEY (delivery_incident_id)
        REFERENCES delivery_incident (delivery_incident_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_evidence_reference_incident_positive CHECK (delivery_incident_id > 0),
    CONSTRAINT chk_evidence_reference_source_type CHECK (CAST(source_type AS BINARY) IN (
        'PURCHASE_ORDER', 'PURCHASE_ORDER_LINE', 'SUPPLIER_CONFIRMATION',
        'GOODS_RECEIPT_NOTE', 'GOODS_RECEIPT_LINE', 'PROCUREMENT_INVOICE',
        'PROCUREMENT_INVOICE_LINE', 'INVENTORY_SNAPSHOT', 'PRODUCTION_REQUIREMENT')),
    -- Reject non-ASCII digits and line breaks without numeric coercion.
    CONSTRAINT chk_evidence_reference_source_id CHECK (
        CHAR_LENGTH(source_record_id) BETWEEN 1 AND 19
        AND LEFT(source_record_id, 1) <> '0'
        AND NOT REGEXP_LIKE(source_record_id, '[^0-9]', 'c')
        AND (CHAR_LENGTH(source_record_id) < 19
             OR CAST(source_record_id AS BINARY) <= '9223372036854775807')
    ),
    CONSTRAINT chk_evidence_reference_role CHECK (CAST(evidence_role AS BINARY) IN (
        'ORDER_CONTEXT', 'ORDERED_QUANTITY', 'SUPPLIER_DELIVERY_CLAIM',
        'SUPPLIER_DELIVERY_COMMITMENT', 'RECEIPT_CONTEXT', 'WAREHOUSE_RECEIPT',
        'INVOICE_CLAIM', 'USABLE_INVENTORY', 'PRODUCTION_DEMAND')),
    CONSTRAINT chk_evidence_reference_source_role CHECK (
        (source_type = 'PURCHASE_ORDER' AND evidence_role IN ('ORDER_CONTEXT'))
        OR (source_type = 'PURCHASE_ORDER_LINE' AND evidence_role IN ('ORDERED_QUANTITY'))
        OR (source_type = 'SUPPLIER_CONFIRMATION' AND evidence_role IN ('SUPPLIER_DELIVERY_CLAIM', 'SUPPLIER_DELIVERY_COMMITMENT'))
        OR (source_type = 'GOODS_RECEIPT_NOTE' AND evidence_role IN ('RECEIPT_CONTEXT'))
        OR (source_type = 'GOODS_RECEIPT_LINE' AND evidence_role IN ('WAREHOUSE_RECEIPT'))
        OR (source_type = 'PROCUREMENT_INVOICE' AND evidence_role IN ('INVOICE_CLAIM'))
        OR (source_type = 'PROCUREMENT_INVOICE_LINE' AND evidence_role IN ('INVOICE_CLAIM'))
        OR (source_type = 'INVENTORY_SNAPSHOT' AND evidence_role IN ('USABLE_INVENTORY'))
        OR (source_type = 'PRODUCTION_REQUIREMENT' AND evidence_role IN ('PRODUCTION_DEMAND'))
    ),
    CONSTRAINT chk_evidence_reference_label CHECK (
        CHAR_LENGTH(TRIM(source_label)) > 0
        AND CHAR_LENGTH(source_label) = CHAR_LENGTH(TRIM(source_label))
    ),
    CONSTRAINT chk_evidence_reference_simulated CHECK (is_simulated IN (0, 1)),
    CONSTRAINT chk_evidence_reference_validity CHECK (CAST(validity_state AS BINARY) IN (
        'UNASSESSED', 'VALID', 'INVALID',
        'DUPLICATE', 'SUPERSEDED', 'CONFLICTING',
        'INSUFFICIENT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
