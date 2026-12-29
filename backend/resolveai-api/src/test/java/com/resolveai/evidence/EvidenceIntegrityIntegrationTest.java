package com.resolveai.evidence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import static com.resolveai.evidence.EvidenceRole.*;
import static com.resolveai.evidence.EvidenceSourceType.*;
import static com.resolveai.evidence.EvidenceValidityState.*;
import static org.assertj.core.api.Assertions.*;

class EvidenceIntegrityIntegrationTest extends EvidenceTestSupport {
    private void insert(long target, String type, String source, String role, String label, int simulation, String state) {
        jdbc.update("""
                INSERT INTO evidence_reference (delivery_incident_id,source_type,source_record_id,
                    evidence_role,source_label,is_simulated,validity_state) VALUES (?,?,?,?,?,?,?)
                """, target, type, source, role, label, simulation, state);
    }

    private void order(long target, String source) {
        insert(target, "PURCHASE_ORDER", source, "ORDER_CONTEXT", code, 1, "VALID");
    }

    @ParameterizedTest
    @CsvSource({"0,false", "1000000000,false", "9223372036854775807,false",
                "0,true", "1000000000,true", "9223372036854775807,true"})
    void rejectsIncident(long missing, boolean update) {
        Long id = update ? refs.append(observation(incident)) : null;
        assertThat(count("SELECT COUNT(*) FROM delivery_incident WHERE delivery_incident_id=?", missing)).isZero();
        rejects(missing == 0 ? 3819 : 1452,
                missing == 0 ? "chk_evidence_reference_incident_positive" : "fk_evidence_reference_incident",
                () -> {
                    if (update) {
                        jdbc.update("UPDATE evidence_reference SET delivery_incident_id=? WHERE evidence_reference_id=?",
                                missing, id);
                    } else {
                        order(missing, "1");
                    }
                });
    }

    @ParameterizedTest
    @MethodSource("com.resolveai.evidence.EvidenceReferenceTest#invalidIds")
    void invalidSource(String id) {
        rejects(3819, "chk_evidence_reference_source_id", () -> order(incident, id));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "999999999999999999", "1000000000000000000", "9223372036854775807"})
    void canonicalBoundaries(String id) {
        order(incident, id);
        assertThat(refs.findBySource(PURCHASE_ORDER, id, incident, 0, 1))
                .extracting(EvidenceReference::sourceRecordId).containsExactly(id);
    }

    @ParameterizedTest
    @CsvSource({
        "purchase_order,ORDER_CONTEXT,VALID,source_type",
        "PURCHASE_ORDER,order_context,VALID,role",
        "PURCHASE_ORDER,ORDER_CONTEXT,valid,validity",
        "PURCHASE_ORDER,ORDER_CONTEXT,UNKNOWN,validity",
        "PURCHASE_ORDER,ORDER_CONTEXT,VALIDX,validity",
        "SUPPLIER_CONFIRMATION,WAREHOUSE_RECEIPT,VALID,source_role",
        "GOODS_RECEIPT_NOTE,WAREHOUSE_RECEIPT,VALID,source_role",
        "PROCUREMENT_INVOICE,ORDERED_QUANTITY,VALID,source_role"
    })
    void rejectsClassification(String type, String role, String state, String constraint) {
        rejects(3819, "chk_evidence_reference_" + constraint, () -> insert(incident, type, "1", role, code, 1, state));
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", " padded", "padded "})
    void label(String label) {
        rejects(3819, "chk_evidence_reference_label", () ->
                insert(incident, "PURCHASE_ORDER", "1", "ORDER_CONTEXT", label, 1, "VALID"));
    }

    @Test
    void simulation() {
        rejects(3819, "chk_evidence_reference_simulated", () ->
                insert(incident, "PURCHASE_ORDER", "1", "ORDER_CONTEXT", code, 2, "VALID"));
    }

    @Test
    void protectsParentKey() {
        refs.append(observation(incident));
        assertThat(count("SELECT COUNT(*) FROM delivery_incident WHERE delivery_incident_id=?", Long.MAX_VALUE)).isZero();
        rejects(1451, "fk_evidence_reference_incident", () -> jdbc.update(
                "UPDATE delivery_incident SET delivery_incident_id=? WHERE delivery_incident_id=?", Long.MAX_VALUE, incident));
    }

    @Test
    void indexes() {
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(index_name, ':', non_unique, ':', GROUP_CONCAT(column_name ORDER BY seq_in_index))
                FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='evidence_reference'
                GROUP BY index_name,non_unique
                """, String.class)).containsExactlyInAnyOrder(
                "PRIMARY:0:evidence_reference_id",
                "idx_evidence_reference_incident_time:1:delivery_incident_id,observed_at,evidence_reference_id",
                "idx_evidence_reference_source:1:source_type,source_record_id,delivery_incident_id,observed_at,evidence_reference_id");
    }

    @Test
    void restrictiveRelationship() {
        assertThat(count("""
                SELECT COUNT(*) FROM information_schema.referential_constraints r
                JOIN information_schema.key_column_usage k USING (constraint_schema, constraint_name, table_name)
                WHERE r.constraint_schema=DATABASE() AND r.table_name='evidence_reference'
                  AND r.constraint_name='fk_evidence_reference_incident' AND r.referenced_table_name='delivery_incident'
                  AND k.column_name='delivery_incident_id' AND k.referenced_column_name='delivery_incident_id'
                  AND r.delete_rule='RESTRICT' AND r.update_rule='RESTRICT'
                """)).isOne();
    }

    @Test
    void enforcedChecks() {
        assertThat(jdbc.queryForList("""
                SELECT constraint_name FROM information_schema.table_constraints
                WHERE table_schema=DATABASE() AND table_name='evidence_reference'
                AND constraint_type='CHECK' AND enforced='YES'
                """, String.class)).containsExactlyInAnyOrder(
                "chk_evidence_reference_incident_positive", "chk_evidence_reference_source_type",
                "chk_evidence_reference_source_id", "chk_evidence_reference_role", "chk_evidence_reference_source_role",
                "chk_evidence_reference_label", "chk_evidence_reference_simulated", "chk_evidence_reference_validity");
    }
}
