-- Supplier payment requests are source evidence. UTC sessions supply recorded_at.
CREATE TABLE procurement_invoice (
    procurement_invoice_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    supplier_invoice_number VARCHAR(100) NOT NULL,
    supplier_id BIGINT UNSIGNED NOT NULL,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    invoice_date DATE NOT NULL,
    invoice_amount DECIMAL(19,4) NULL,
    currency_code VARCHAR(3) NULL,
    source_reference VARCHAR(255) NOT NULL,
    is_simulated BOOLEAN NOT NULL,
    recorded_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (procurement_invoice_id),
    UNIQUE KEY uq_proc_invoice_id_order (procurement_invoice_id, purchase_order_id),
    KEY idx_proc_invoice_order_supplier (purchase_order_id, supplier_id),
    KEY idx_proc_invoice_supplier_number (supplier_id, supplier_invoice_number),
    KEY idx_proc_invoice_source (supplier_id, source_reference),
    CONSTRAINT fk_proc_invoice_order_supplier FOREIGN KEY (purchase_order_id, supplier_id)
        REFERENCES purchase_order (purchase_order_id, supplier_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_proc_invoice_number CHECK (CHAR_LENGTH(TRIM(supplier_invoice_number)) > 0),
    CONSTRAINT chk_proc_invoice_source CHECK (CHAR_LENGTH(TRIM(source_reference)) > 0),
    CONSTRAINT chk_proc_invoice_simulated CHECK (is_simulated IN (0, 1)),
    CONSTRAINT chk_proc_invoice_amount CHECK (invoice_amount IS NULL OR invoice_amount >= 0),
    -- Compare byte values for A-Z independently of the case/accent-insensitive collation.
    CONSTRAINT chk_proc_invoice_currency CHECK (currency_code IS NULL OR (
        OCTET_LENGTH(currency_code) = 3
        AND ASCII(SUBSTRING(currency_code, 1, 1)) BETWEEN 65 AND 90
        AND ASCII(SUBSTRING(currency_code, 2, 1)) BETWEEN 65 AND 90
        AND ASCII(SUBSTRING(currency_code, 3, 1)) BETWEEN 65 AND 90
    )),
    CONSTRAINT chk_proc_invoice_amount_currency CHECK (invoice_amount IS NULL OR currency_code IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE procurement_invoice_line (
    procurement_invoice_line_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    procurement_invoice_id BIGINT UNSIGNED NOT NULL,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    po_line_id BIGINT UNSIGNED NOT NULL,
    invoiced_quantity DECIMAL(19,4) NOT NULL,
    unit_price DECIMAL(19,6) NULL,
    line_amount DECIMAL(19,4) NULL,
    PRIMARY KEY (procurement_invoice_line_id),
    KEY idx_proc_invoice_line_header (procurement_invoice_id, purchase_order_id),
    KEY idx_proc_invoice_line_po_line (po_line_id, purchase_order_id),
    CONSTRAINT fk_proc_invoice_line_header FOREIGN KEY (procurement_invoice_id, purchase_order_id)
        REFERENCES procurement_invoice (procurement_invoice_id, purchase_order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_proc_invoice_line_po_line FOREIGN KEY (po_line_id, purchase_order_id)
        REFERENCES purchase_order_line (po_line_id, purchase_order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_proc_invoice_line_quantity CHECK (invoiced_quantity > 0),
    CONSTRAINT chk_proc_invoice_unit_price CHECK (unit_price IS NULL OR unit_price >= 0),
    CONSTRAINT chk_proc_invoice_line_amount CHECK (line_amount IS NULL OR line_amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
