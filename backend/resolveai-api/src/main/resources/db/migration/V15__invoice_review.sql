-- InnoDB, UTC. Application permissions must exclude DELETE and decision UPDATE.
CREATE TABLE invoice_review (
  invoice_review_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  business_case_id BIGINT UNSIGNED NOT NULL,
  delivery_incident_id BIGINT UNSIGNED NOT NULL,
  procurement_invoice_id BIGINT UNSIGNED NOT NULL,
  purchase_order_id BIGINT UNSIGNED NOT NULL,
  po_line_id BIGINT UNSIGNED NOT NULL,
  requested_by_user_id BIGINT UNSIGNED NOT NULL,
  requested_action VARCHAR(40) NOT NULL,
  review_status VARCHAR(24) NOT NULL,
  request_evidence JSON NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  closed_at DATETIME(3),
  UNIQUE KEY uq_review_invoice (procurement_invoice_id),
  CONSTRAINT fk_review_case FOREIGN KEY (business_case_id) REFERENCES business_case(business_case_id) ON DELETE RESTRICT,
  CONSTRAINT fk_review_incident FOREIGN KEY (delivery_incident_id) REFERENCES delivery_incident(delivery_incident_id) ON DELETE RESTRICT,
  CONSTRAINT fk_review_invoice FOREIGN KEY (procurement_invoice_id,purchase_order_id) REFERENCES procurement_invoice(procurement_invoice_id,purchase_order_id) ON DELETE RESTRICT,
  CONSTRAINT fk_review_po_line FOREIGN KEY (po_line_id,purchase_order_id) REFERENCES purchase_order_line(po_line_id,purchase_order_id) ON DELETE RESTRICT,
  CONSTRAINT fk_review_requester FOREIGN KEY (requested_by_user_id) REFERENCES app_user(user_id) ON DELETE RESTRICT,
  CONSTRAINT chk_review_action CHECK (CAST(requested_action AS BINARY)='REQUEST_FINANCE_REVIEW'),
  CONSTRAINT chk_review_lifecycle CHECK (
    (CAST(review_status AS BINARY) IN ('PENDING_REVIEW','UNDER_REVIEW') AND closed_at IS NULL) OR
    (CAST(review_status AS BINARY) IN ('APPROVED','REJECTED') AND closed_at IS NOT NULL)),
  CONSTRAINT chk_review_evidence CHECK (JSON_TYPE(request_evidence)='OBJECT')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE approval_assignment (
  approval_assignment_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  invoice_review_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  permission_code VARCHAR(32) NOT NULL,
  assigned_by_user_id BIGINT UNSIGNED NOT NULL,
  assigned_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  valid_until DATETIME(3),
  active BOOLEAN NOT NULL,
  UNIQUE KEY uq_review_assignment (invoice_review_id),
  UNIQUE KEY uq_review_reviewer (invoice_review_id,user_id),
  KEY idx_review_queue (user_id,active,invoice_review_id),
  CONSTRAINT fk_assignment_review FOREIGN KEY (invoice_review_id) REFERENCES invoice_review(invoice_review_id) ON DELETE RESTRICT,
  CONSTRAINT fk_assignment_user FOREIGN KEY (user_id) REFERENCES app_user(user_id) ON DELETE RESTRICT,
  CONSTRAINT fk_assignment_creator FOREIGN KEY (assigned_by_user_id) REFERENCES app_user(user_id) ON DELETE RESTRICT,
  CONSTRAINT chk_assignment_distinct CHECK (user_id<>assigned_by_user_id),
  CONSTRAINT chk_assignment_permission CHECK (CAST(permission_code AS BINARY)='REVIEW_INVOICE'),
  CONSTRAINT chk_assignment_active CHECK (active IN (0,1)),
  CONSTRAINT chk_assignment_time CHECK (valid_until IS NULL OR valid_until>assigned_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE invoice_review_decision (
  invoice_review_decision_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  invoice_review_id BIGINT UNSIGNED NOT NULL,
  actor_user_id BIGINT UNSIGNED NOT NULL,
  from_status VARCHAR(24) NOT NULL,
  to_status VARCHAR(24) NOT NULL,
  decision_note VARCHAR(500) NOT NULL,
  evidence_snapshot JSON NOT NULL,
  audit_event_id BIGINT UNSIGNED NOT NULL,
  decided_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uq_review_step (invoice_review_id,from_status),
  UNIQUE KEY uq_review_event (audit_event_id),
  CONSTRAINT fk_decision_actor FOREIGN KEY (invoice_review_id,actor_user_id)
    REFERENCES approval_assignment(invoice_review_id,user_id) ON DELETE RESTRICT,
  CONSTRAINT fk_decision_event FOREIGN KEY (audit_event_id) REFERENCES audit_event(audit_event_id) ON DELETE RESTRICT,
  CONSTRAINT chk_decision_transition CHECK (
    (CAST(from_status AS BINARY)='PENDING_REVIEW' AND CAST(to_status AS BINARY)='UNDER_REVIEW') OR
    (CAST(from_status AS BINARY)='UNDER_REVIEW' AND CAST(to_status AS BINARY) IN ('APPROVED','REJECTED'))),
  CONSTRAINT chk_decision_note CHECK (CHAR_LENGTH(TRIM(decision_note))>0),
  CONSTRAINT chk_decision_evidence CHECK (JSON_TYPE(evidence_snapshot)='OBJECT')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
