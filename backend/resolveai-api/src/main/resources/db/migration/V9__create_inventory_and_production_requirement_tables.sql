-- Independent source observations. UTC writer sessions supply recorded_at.
CREATE TABLE inventory_snapshot (
    inventory_snapshot_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    product_id BIGINT UNSIGNED NOT NULL,
    usable_quantity DECIMAL(19,4) NOT NULL,
    unit_of_measure VARCHAR(30) NOT NULL,
    snapshot_at DATETIME(3) NOT NULL,
    recorded_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    source_reference VARCHAR(255) NOT NULL,
    is_simulated BOOLEAN NOT NULL,
    PRIMARY KEY (inventory_snapshot_id),
    KEY idx_inventory_product_context_time (product_id, is_simulated, snapshot_at, inventory_snapshot_id),
    KEY idx_inventory_product_source (product_id, source_reference),
    CONSTRAINT fk_inventory_snapshot_product FOREIGN KEY (product_id)
        REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_inventory_product_positive CHECK (product_id > 0),
    CONSTRAINT chk_inventory_usable_quantity CHECK (usable_quantity >= 0),
    CONSTRAINT chk_inventory_unit CHECK (CHAR_LENGTH(TRIM(unit_of_measure)) > 0),
    CONSTRAINT chk_inventory_source CHECK (CHAR_LENGTH(TRIM(source_reference)) > 0),
    CONSTRAINT chk_inventory_simulated CHECK (is_simulated IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE production_requirement (
    production_requirement_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    po_line_id BIGINT UNSIGNED NOT NULL,
    required_quantity DECIMAL(19,4) NOT NULL,
    required_by DATETIME(3) NOT NULL,
    recorded_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    source_reference VARCHAR(255) NOT NULL,
    is_simulated BOOLEAN NOT NULL,
    PRIMARY KEY (production_requirement_id),
    KEY idx_requirement_line_context_deadline (po_line_id, is_simulated, required_by, production_requirement_id),
    KEY idx_requirement_line_source (po_line_id, source_reference),
    CONSTRAINT fk_production_requirement_po_line FOREIGN KEY (po_line_id)
        REFERENCES purchase_order_line (po_line_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_requirement_po_line_positive CHECK (po_line_id > 0),
    CONSTRAINT chk_requirement_quantity CHECK (required_quantity > 0),
    CONSTRAINT chk_requirement_source CHECK (CHAR_LENGTH(TRIM(source_reference)) > 0),
    CONSTRAINT chk_requirement_simulated CHECK (is_simulated IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
