-- All writers use UTC. A correlation groups events and is intentionally non-unique.
CREATE TABLE audit_event (
    audit_event_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    business_case_id BIGINT UNSIGNED NULL,
    actor_type VARCHAR(20) NOT NULL,
    actor_user_id BIGINT UNSIGNED NULL,
    action_type VARCHAR(80) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id BIGINT UNSIGNED NOT NULL,
    occurred_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    outcome VARCHAR(20) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    source_reference VARCHAR(255) NULL,
    details TEXT NULL,
    PRIMARY KEY (audit_event_id),
    KEY idx_audit_event_case_time (business_case_id, occurred_at, audit_event_id),
    KEY idx_audit_event_actor_time (actor_user_id, occurred_at, audit_event_id),
    KEY idx_audit_event_entity_time (entity_type, entity_id, occurred_at, audit_event_id),
    KEY idx_audit_event_correlation (correlation_id, occurred_at, audit_event_id),
    CONSTRAINT fk_audit_event_case FOREIGN KEY (business_case_id)
        REFERENCES business_case (business_case_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_audit_event_actor FOREIGN KEY (actor_user_id)
        REFERENCES app_user (user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_audit_event_case_positive CHECK (business_case_id IS NULL OR business_case_id > 0),
    CONSTRAINT chk_audit_event_actor_positive CHECK (actor_user_id IS NULL OR actor_user_id > 0),
    CONSTRAINT chk_audit_event_actor_type CHECK (CAST(actor_type AS BINARY) IN ('USER', 'SYSTEM')),
    CONSTRAINT chk_audit_event_actor_consistency CHECK (
        (actor_type <> 'USER' OR actor_user_id IS NOT NULL)
        AND (actor_type <> 'SYSTEM' OR actor_user_id IS NULL)
    ),
    CONSTRAINT chk_audit_event_action CHECK (CHAR_LENGTH(TRIM(action_type)) > 0),
    CONSTRAINT chk_audit_event_entity_type CHECK (CHAR_LENGTH(TRIM(entity_type)) > 0),
    CONSTRAINT chk_audit_event_entity_positive CHECK (entity_id > 0),
    CONSTRAINT chk_audit_event_outcome CHECK (CAST(outcome AS BINARY) IN ('SUCCESS', 'DENIED', 'FAILURE')),
    CONSTRAINT chk_audit_event_correlation CHECK (CHAR_LENGTH(TRIM(correlation_id)) > 0),
    CONSTRAINT chk_audit_event_source CHECK (source_reference IS NULL OR CHAR_LENGTH(TRIM(source_reference)) > 0),
    CONSTRAINT chk_audit_event_details CHECK (details IS NULL OR CHAR_LENGTH(TRIM(details)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
