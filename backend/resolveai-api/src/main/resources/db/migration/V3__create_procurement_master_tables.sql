-- DATETIME values require UTC sessions for all writers.
CREATE TABLE supplier (
    supplier_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    supplier_code VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    active BOOLEAN NOT NULL,
    is_simulated BOOLEAN NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (supplier_id),
    UNIQUE KEY uq_supplier_code (supplier_code),
    CONSTRAINT chk_supplier_code CHECK (CHAR_LENGTH(TRIM(supplier_code)) > 0),
    CONSTRAINT chk_supplier_name CHECK (CHAR_LENGTH(TRIM(name)) > 0),
    CONSTRAINT chk_supplier_active CHECK (active IN (0, 1)),
    CONSTRAINT chk_supplier_simulated CHECK (is_simulated IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE product (
    product_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    product_code VARCHAR(50) NOT NULL,
    description VARCHAR(255) NOT NULL,
    unit_of_measure VARCHAR(30) NOT NULL,
    active BOOLEAN NOT NULL,
    is_simulated BOOLEAN NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (product_id),
    UNIQUE KEY uq_product_code (product_code),
    CONSTRAINT chk_product_code CHECK (CHAR_LENGTH(TRIM(product_code)) > 0),
    CONSTRAINT chk_product_description CHECK (CHAR_LENGTH(TRIM(description)) > 0),
    CONSTRAINT chk_product_unit_of_measure CHECK (CHAR_LENGTH(TRIM(unit_of_measure)) > 0),
    CONSTRAINT chk_product_active CHECK (active IN (0, 1)),
    CONSTRAINT chk_product_simulated CHECK (is_simulated IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
