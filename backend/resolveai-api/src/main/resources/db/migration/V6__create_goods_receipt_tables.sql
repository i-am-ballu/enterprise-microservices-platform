-- One immutable warehouse document revision. Writer sessions use UTC.
CREATE TABLE goods_receipt_note (
    grn_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    supplier_id BIGINT UNSIGNED NOT NULL,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    source_grn_number VARCHAR(100) NOT NULL,
    document_revision INT NOT NULL,
    receipt_date DATE NOT NULL,
    document_status VARCHAR(30) NOT NULL,
    supersedes_grn_id BIGINT UNSIGNED NULL,
    duplicate_of_grn_id BIGINT UNSIGNED NULL,
    is_simulated BOOLEAN NOT NULL,
    source_reference VARCHAR(255) NOT NULL,
    recorded_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    recorded_by_user_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (grn_id),
    UNIQUE KEY uq_grn_document_identity (supplier_id, source_grn_number, document_revision),
    UNIQUE KEY uq_grn_id_order (grn_id, purchase_order_id),
    UNIQUE KEY uq_grn_id_supplier_order (grn_id, supplier_id, purchase_order_id),
    UNIQUE KEY uq_grn_supersedes (supersedes_grn_id),
    KEY idx_grn_order_supplier (purchase_order_id, supplier_id),
    KEY idx_grn_recorded_by (recorded_by_user_id),
    KEY idx_grn_supersedes_supplier_order (supersedes_grn_id, supplier_id, purchase_order_id),
    KEY idx_grn_duplicate_supplier_order (duplicate_of_grn_id, supplier_id, purchase_order_id),
    CONSTRAINT fk_grn_order_supplier FOREIGN KEY (purchase_order_id, supplier_id)
        REFERENCES purchase_order (purchase_order_id, supplier_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_grn_recorded_by FOREIGN KEY (recorded_by_user_id)
        REFERENCES app_user (user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    -- Leave the two checked link columns on InnoDB's restrictive default.
    CONSTRAINT fk_grn_supersedes FOREIGN KEY (supersedes_grn_id, supplier_id, purchase_order_id)
        REFERENCES goods_receipt_note (grn_id, supplier_id, purchase_order_id),
    CONSTRAINT fk_grn_duplicate FOREIGN KEY (duplicate_of_grn_id, supplier_id, purchase_order_id)
        REFERENCES goods_receipt_note (grn_id, supplier_id, purchase_order_id),
    CONSTRAINT chk_grn_relationship CHECK (supersedes_grn_id IS NULL OR duplicate_of_grn_id IS NULL),
    CONSTRAINT chk_grn_rejected_attempt CHECK (supersedes_grn_id IS NULL OR document_status <> 'REJECTED'),
    CONSTRAINT chk_grn_number CHECK (CHAR_LENGTH(TRIM(source_grn_number)) > 0),
    CONSTRAINT chk_grn_revision CHECK (document_revision > 0),
    CONSTRAINT chk_grn_source CHECK (CHAR_LENGTH(TRIM(source_reference)) > 0),
    CONSTRAINT chk_grn_simulated CHECK (is_simulated IN (0, 1)),
    CONSTRAINT chk_grn_status CHECK (CAST(document_status AS BINARY) IN
        ('ACCEPTED', 'POSTED', 'CANCELLED', 'REVERSED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE goods_receipt_line (
    grn_line_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    grn_id BIGINT UNSIGNED NOT NULL,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    po_line_id BIGINT UNSIGNED NOT NULL,
    received_quantity DECIMAL(19,4) NOT NULL,
    line_status VARCHAR(30) NOT NULL,
    source_line_reference VARCHAR(100) NULL,
    PRIMARY KEY (grn_line_id),
    KEY idx_grn_line_header_order (grn_id, purchase_order_id),
    KEY idx_grn_line_po_line_order (po_line_id, purchase_order_id),
    CONSTRAINT fk_grn_line_header FOREIGN KEY (grn_id, purchase_order_id)
        REFERENCES goods_receipt_note (grn_id, purchase_order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_grn_line_po_line FOREIGN KEY (po_line_id, purchase_order_id)
        REFERENCES purchase_order_line (po_line_id, purchase_order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_grn_line_status CHECK (CAST(line_status AS BINARY) IN
        ('ACCEPTED', 'POSTED', 'CANCELLED', 'REVERSED', 'REJECTED')),
    CONSTRAINT chk_grn_line_quantity CHECK (received_quantity > 0 OR
        (received_quantity = 0 AND line_status IN ('CANCELLED', 'REVERSED', 'REJECTED'))),
    CONSTRAINT chk_grn_line_reference CHECK (source_line_reference IS NULL OR CHAR_LENGTH(TRIM(source_line_reference)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
