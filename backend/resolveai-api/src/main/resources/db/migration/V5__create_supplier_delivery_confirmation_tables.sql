-- Supplier statements are evidence only. UTC sessions supply recorded_at.
CREATE TABLE supplier_confirmation (
    confirmation_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    supplier_id BIGINT UNSIGNED NOT NULL,
    po_line_id BIGINT UNSIGNED NOT NULL,
    supplier_reference VARCHAR(100) NOT NULL,
    document_revision INT NOT NULL,
    confirmation_type VARCHAR(30) NOT NULL,
    confirmed_quantity DECIMAL(19,4) NOT NULL,
    promised_at DATETIME(3) NULL,
    recorded_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    is_simulated BOOLEAN NOT NULL,
    source_reference VARCHAR(255) NOT NULL,
    supersedes_confirmation_id BIGINT UNSIGNED NULL,
    PRIMARY KEY (confirmation_id),
    UNIQUE KEY uq_confirmation_identity (supplier_id, supplier_reference, document_revision, po_line_id),
    UNIQUE KEY uq_confirmation_id_line_order (confirmation_id, po_line_id, purchase_order_id),
    UNIQUE KEY uq_confirmation_supersedes (supersedes_confirmation_id),
    KEY idx_confirmation_order_supplier (purchase_order_id, supplier_id),
    KEY idx_confirmation_line_order (po_line_id, purchase_order_id),
    KEY idx_confirmation_supersedes_line_order (supersedes_confirmation_id, po_line_id, purchase_order_id),
    CONSTRAINT fk_confirmation_order_supplier FOREIGN KEY (purchase_order_id, supplier_id)
        REFERENCES purchase_order (purchase_order_id, supplier_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_confirmation_line_order FOREIGN KEY (po_line_id, purchase_order_id)
        REFERENCES purchase_order_line (po_line_id, purchase_order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_confirmation_supersedes FOREIGN KEY (supersedes_confirmation_id, po_line_id, purchase_order_id)
        REFERENCES supplier_confirmation (confirmation_id, po_line_id, purchase_order_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_confirmation_reference CHECK (CHAR_LENGTH(TRIM(supplier_reference)) > 0),
    CONSTRAINT chk_confirmation_source CHECK (CHAR_LENGTH(TRIM(source_reference)) > 0),
    CONSTRAINT chk_confirmation_revision CHECK (document_revision > 0),
    CONSTRAINT chk_confirmation_type CHECK (
        CAST(confirmation_type AS BINARY) IN ('DELIVERY_CLAIM', 'DELIVERY_COMMITMENT')),
    CONSTRAINT chk_confirmation_quantity CHECK (
        confirmed_quantity > 0 OR (confirmation_type = 'DELIVERY_CLAIM' AND confirmed_quantity = 0)),
    CONSTRAINT chk_confirmation_promise CHECK (
        confirmation_type <> 'DELIVERY_COMMITMENT' OR promised_at IS NOT NULL),
    CONSTRAINT chk_confirmation_simulated CHECK (is_simulated IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
