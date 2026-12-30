CREATE TABLE warehouse_receipt_review (
    receipt_review_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    grn_id BIGINT UNSIGNED NOT NULL,
    related_grn_id BIGINT UNSIGNED NULL,
    evidence_reference_id BIGINT UNSIGNED NULL,
    reviewed_by_user_id BIGINT UNSIGNED NOT NULL,
    review_revision INT NOT NULL,
    review_outcome VARCHAR(40) NOT NULL,
    reason_code VARCHAR(50) NOT NULL,
    request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reviewed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    is_simulated BOOLEAN NOT NULL,
    PRIMARY KEY (receipt_review_id),
    UNIQUE KEY uq_receipt_review_grn_revision (grn_id, review_revision),
    UNIQUE KEY uq_receipt_review_request (request_id),
    KEY idx_receipt_review_related (related_grn_id),
    KEY idx_receipt_review_evidence (evidence_reference_id),
    KEY idx_receipt_review_reviewer_time (reviewed_by_user_id, reviewed_at, receipt_review_id),
    CONSTRAINT fk_receipt_review_grn FOREIGN KEY (grn_id)
        REFERENCES goods_receipt_note (grn_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_receipt_review_related_grn FOREIGN KEY (related_grn_id)
        REFERENCES goods_receipt_note (grn_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_receipt_review_evidence FOREIGN KEY (evidence_reference_id)
        REFERENCES evidence_reference (evidence_reference_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_receipt_review_reviewer FOREIGN KEY (reviewed_by_user_id)
        REFERENCES app_user (user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_receipt_review_grn_positive CHECK (grn_id > 0),
    CONSTRAINT chk_receipt_review_related_positive CHECK (related_grn_id IS NULL OR related_grn_id > 0),
    CONSTRAINT chk_receipt_review_evidence_positive CHECK (evidence_reference_id IS NULL OR evidence_reference_id > 0),
    CONSTRAINT chk_receipt_review_reviewer_positive CHECK (reviewed_by_user_id > 0),
    CONSTRAINT chk_receipt_review_revision CHECK (review_revision > 0),
    CONSTRAINT chk_receipt_review_distinct_grns CHECK (related_grn_id IS NULL OR related_grn_id <> grn_id),
    CONSTRAINT chk_receipt_review_outcome CHECK (CAST(review_outcome AS BINARY) IN
        ('CONFIRMED_RECEIPT','CONFIRMED_DUPLICATE','CONFIRMED_REPLACEMENT',
         'REJECTED_CORRECTION','UNRESOLVED','INSUFFICIENT_EVIDENCE')),
    CONSTRAINT chk_receipt_review_reason CHECK (CAST(reason_code AS BINARY) IN
        ('RECEIPT_VERIFIED','DUPLICATE_DOCUMENT','CORRECTION_VERIFIED','CORRECTION_REJECTED',
         'CONFLICTING_RECEIPT_DETAILS','AMBIGUOUS_RECEIPT_LINES','MISSING_REQUIRED_EVIDENCE')),
    CONSTRAINT chk_receipt_review_outcome_reason CHECK (
        (review_outcome='CONFIRMED_RECEIPT' AND reason_code='RECEIPT_VERIFIED') OR
        (review_outcome='CONFIRMED_DUPLICATE' AND reason_code='DUPLICATE_DOCUMENT') OR
        (review_outcome='CONFIRMED_REPLACEMENT' AND reason_code='CORRECTION_VERIFIED') OR
        (review_outcome='REJECTED_CORRECTION' AND reason_code='CORRECTION_REJECTED') OR
        (review_outcome='UNRESOLVED' AND reason_code IN ('CONFLICTING_RECEIPT_DETAILS','AMBIGUOUS_RECEIPT_LINES')) OR
        (review_outcome='INSUFFICIENT_EVIDENCE' AND reason_code='MISSING_REQUIRED_EVIDENCE')
    ),
    CONSTRAINT chk_receipt_review_related_scope CHECK (
        (review_outcome='CONFIRMED_RECEIPT' AND related_grn_id IS NULL) OR
        (review_outcome IN ('CONFIRMED_DUPLICATE','CONFIRMED_REPLACEMENT','REJECTED_CORRECTION')
            AND related_grn_id IS NOT NULL) OR
        review_outcome IN ('UNRESOLVED','INSUFFICIENT_EVIDENCE')
    ),
    CONSTRAINT chk_receipt_review_simulated CHECK (is_simulated IN (0,1)),
    CONSTRAINT chk_receipt_review_request CHECK (
        CHAR_LENGTH(request_id)=36 AND request_id <> '00000000-0000-0000-0000-000000000000'
        AND REGEXP_LIKE(request_id,'^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$','c')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
