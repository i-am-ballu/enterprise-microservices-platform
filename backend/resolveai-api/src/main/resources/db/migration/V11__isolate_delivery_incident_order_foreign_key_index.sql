ALTER TABLE delivery_incident
    ADD INDEX idx_delivery_incident_order (
        purchase_order_id
    ),
    DROP INDEX idx_delivery_incident_order_scope;
