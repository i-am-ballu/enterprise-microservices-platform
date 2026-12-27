-- UTC sessions supply created_at. ordered_at is a business date.
CREATE TABLE purchase_order (
    purchase_order_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    po_number VARCHAR(50) NOT NULL,
    supplier_id BIGINT UNSIGNED NOT NULL,
    created_by_user_id BIGINT UNSIGNED NOT NULL,
    status VARCHAR(30) NOT NULL,
    ordered_at DATE NOT NULL,
    is_simulated BOOLEAN NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (purchase_order_id),
    UNIQUE KEY uq_purchase_order_number (po_number),
    UNIQUE KEY uq_purchase_order_id_supplier (purchase_order_id, supplier_id),
    KEY idx_purchase_order_supplier (supplier_id),
    KEY idx_purchase_order_creator (created_by_user_id),
    CONSTRAINT fk_purchase_order_supplier FOREIGN KEY (supplier_id)
        REFERENCES supplier (supplier_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_purchase_order_creator FOREIGN KEY (created_by_user_id)
        REFERENCES app_user (user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_purchase_order_number CHECK (CHAR_LENGTH(TRIM(po_number)) > 0),
    CONSTRAINT chk_purchase_order_status CHECK (CAST(status AS BINARY) = 'OPEN'),
    CONSTRAINT chk_purchase_order_simulated CHECK (is_simulated IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE purchase_order_line (
    po_line_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    line_number INT NOT NULL,
    product_id BIGINT UNSIGNED NOT NULL,
    product_code VARCHAR(50) NOT NULL,
    description VARCHAR(255) NOT NULL,
    ordered_quantity DECIMAL(19,4) NOT NULL,
    unit_of_measure VARCHAR(30) NOT NULL,
    PRIMARY KEY (po_line_id),
    UNIQUE KEY uq_po_line_order_number (purchase_order_id, line_number),
    UNIQUE KEY uq_po_line_id_order (po_line_id, purchase_order_id),
    KEY idx_po_line_product (product_id),
    CONSTRAINT fk_po_line_order FOREIGN KEY (purchase_order_id)
        REFERENCES purchase_order (purchase_order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_po_line_product FOREIGN KEY (product_id)
        REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_po_line_number CHECK (line_number > 0),
    CONSTRAINT chk_po_line_quantity CHECK (ordered_quantity > 0),
    CONSTRAINT chk_po_line_product_code CHECK (CHAR_LENGTH(TRIM(product_code)) > 0),
    CONSTRAINT chk_po_line_description CHECK (CHAR_LENGTH(TRIM(description)) > 0),
    CONSTRAINT chk_po_line_unit CHECK (CHAR_LENGTH(TRIM(unit_of_measure)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
