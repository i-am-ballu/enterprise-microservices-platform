-- UTC writer sessions supply creation and first-persistence timestamps.
CREATE TABLE business_case (
    business_case_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    case_number VARCHAR(50) NOT NULL,
    title VARCHAR(255) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    created_by_user_id BIGINT UNSIGNED NOT NULL,
    status VARCHAR(30) NOT NULL,
    PRIMARY KEY (business_case_id),
    UNIQUE KEY uq_business_case_number (case_number),
    KEY idx_business_case_creator (created_by_user_id),
    KEY idx_business_case_status_created (status, created_at, business_case_id),
    CONSTRAINT fk_business_case_creator FOREIGN KEY (created_by_user_id)
        REFERENCES app_user (user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_business_case_number CHECK (CHAR_LENGTH(TRIM(case_number)) > 0),
    CONSTRAINT chk_business_case_title CHECK (CHAR_LENGTH(TRIM(title)) > 0),
    CONSTRAINT chk_business_case_creator_positive CHECK (created_by_user_id > 0),
    CONSTRAINT chk_business_case_status CHECK (CAST(status AS BINARY) = 'OPEN')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE delivery_incident (
    delivery_incident_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    business_case_id BIGINT UNSIGNED NOT NULL,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    po_line_id BIGINT UNSIGNED NULL,
    incident_type VARCHAR(50) NOT NULL,
    status VARCHAR(30) NOT NULL,
    priority VARCHAR(20) NOT NULL,
    detected_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    resolved_at DATETIME(3) NULL,
    resolution_summary TEXT NULL,
    PRIMARY KEY (delivery_incident_id),
    KEY idx_delivery_incident_case (business_case_id, detected_at, delivery_incident_id),
    KEY idx_delivery_incident_order_scope (purchase_order_id, po_line_id, incident_type, status),
    KEY idx_delivery_incident_line_order (po_line_id, purchase_order_id),
    KEY idx_delivery_incident_status_detected (status, detected_at, delivery_incident_id),
    CONSTRAINT fk_delivery_incident_case FOREIGN KEY (business_case_id)
        REFERENCES business_case (business_case_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_delivery_incident_order FOREIGN KEY (purchase_order_id)
        REFERENCES purchase_order (purchase_order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_delivery_incident_line_order FOREIGN KEY (po_line_id, purchase_order_id)
        REFERENCES purchase_order_line (po_line_id, purchase_order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_delivery_incident_case_positive CHECK (business_case_id > 0),
    CONSTRAINT chk_delivery_incident_order_positive CHECK (purchase_order_id > 0),
    CONSTRAINT chk_delivery_incident_line_positive CHECK (po_line_id IS NULL OR po_line_id > 0),
    CONSTRAINT chk_delivery_incident_type CHECK (CAST(incident_type AS BINARY) = 'PARTIAL_DELIVERY'),
    CONSTRAINT chk_delivery_incident_status CHECK (CAST(status AS BINARY) IN ('OPEN', 'RESOLVED')),
    CONSTRAINT chk_delivery_incident_priority CHECK (CAST(priority AS BINARY) IN ('UNASSESSED', 'LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT chk_delivery_incident_resolution CHECK (
        (status <> 'OPEN' OR (resolved_at IS NULL AND resolution_summary IS NULL))
        AND (status <> 'RESOLVED' OR (resolved_at IS NOT NULL AND resolution_summary IS NOT NULL
            AND CHAR_LENGTH(TRIM(resolution_summary)) > 0))
    ),
    CONSTRAINT chk_delivery_incident_resolution_time CHECK (resolved_at IS NULL OR resolved_at >= detected_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
