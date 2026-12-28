package com.resolveai.incident.repository;

import com.resolveai.procurement.entity.PurchaseOrder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.transaction.AfterTransaction;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class IncidentOrderIntegrityIntegrationTest extends IncidentTestSupport {
    private static final long MISSING = 1_000_000_000L;
    private Long caseId;

    private Long insert(Long scope) {
        caseId = saveCase().getBusinessCaseId();
        em.flush();
        assertThat(jdbc.update("""
                INSERT INTO delivery_incident
                    (business_case_id, purchase_order_id, po_line_id, incident_type, status, priority)
                VALUES (?, ?, ?, 'PARTIAL_DELIVERY', 'OPEN', 'UNASSESSED')
                """, caseId, orderId, scope)).isOne();
        return jdbc.queryForObject("SELECT delivery_incident_id FROM delivery_incident WHERE business_case_id = ?",
                Long.class, caseId);
    }

    private void absent(long id) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE purchase_order_id = ?",
                Long.class, id)).isZero();
    }

    @Test
    void rejectsOrdinaryMissingOrderWithoutLine() {
        absent(MISSING);
        caseId = saveCase().getBusinessCaseId();
        em.flush();
        rejects(1452, "fk_delivery_incident_order", () -> jdbc.update("""
                INSERT INTO delivery_incident
                    (business_case_id, purchase_order_id, po_line_id, incident_type, status, priority)
                VALUES (?, ?, NULL, 'PARTIAL_DELIVERY', 'OPEN', 'UNASSESSED')
                """, caseId, MISSING));
    }

    @ParameterizedTest
    @ValueSource(longs = {MISSING, Long.MAX_VALUE})
    void rejectsMissingOrderOnUpdate(long missing) {
        Long id = insert(null);
        absent(missing);
        rejects(1452, "fk_delivery_incident_order", () -> jdbc.update(
                "UPDATE delivery_incident SET purchase_order_id = ? WHERE delivery_incident_id = ?", missing, id));
    }

    @Test
    void clearingLineCannotBypassOrderValidation() {
        Long id = insert(lineId);
        absent(MISSING);
        rejects(1452, "fk_delivery_incident_order", () -> jdbc.update("""
                UPDATE delivery_incident SET purchase_order_id = ?, po_line_id = NULL
                WHERE delivery_incident_id = ?
                """, MISSING, id));
    }

    @Test
    void rejectsCrossOrderUpdateWithExistingParents() {
        Long id = insert(lineId);
        var other = new PurchaseOrder(code + "-B", supplier, creatorId, date, true);
        em.persist(other);
        em.flush();
        rejects(1452, "fk_delivery_incident_line_order", () -> jdbc.update(
                "UPDATE delivery_incident SET purchase_order_id = ? WHERE delivery_incident_id = ?",
                other.getPurchaseOrderId(), id));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void acceptsValidFixtureScopeChanges(boolean wide) {
        Long original = wide ? null : lineId;
        Long target = wide ? lineId : null;
        Long id = insert(original);
        var before = incidents.findById(id).orElseThrow();
        assertThat(before.getPoLineId()).isEqualTo(original);
        assertThat(jdbc.update("UPDATE delivery_incident SET po_line_id = ? WHERE delivery_incident_id = ?",
                target, id)).isOne();
        reload();
        var after = incidents.findById(id).orElseThrow();
        assertThat(after.getPoLineId()).isEqualTo(target);
        assertThat(after.getPurchaseOrderId()).isEqualTo(orderId);
        assertThat(after.getBusinessCase().getBusinessCaseId()).isEqualTo(caseId);
        assertThat(after.getDetectedAt()).isEqualTo(before.getDetectedAt());
    }

    @Test
    void isolatesOrderIndexAndPreservesCompositeIndex() {
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(index_name, ':', non_unique, ':', GROUP_CONCAT(column_name ORDER BY seq_in_index))
                FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'delivery_incident'
                GROUP BY index_name, non_unique
                """, String.class)).containsExactlyInAnyOrder(
                "PRIMARY:0:delivery_incident_id",
                "idx_delivery_incident_case:1:business_case_id,detected_at,delivery_incident_id",
                "idx_delivery_incident_order:1:purchase_order_id",
                "idx_delivery_incident_line_order:1:po_line_id,purchase_order_id",
                "idx_delivery_incident_status_detected:1:status,detected_at,delivery_incident_id");
    }

    @Test
    void retainsEveryRestrictiveIncidentForeignKey() {
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(k.table_name, '.', k.constraint_name, ':',
                              GROUP_CONCAT(k.column_name ORDER BY k.ordinal_position), '->',
                              k.referenced_table_name, '.',
                              GROUP_CONCAT(k.referenced_column_name ORDER BY k.ordinal_position))
                FROM information_schema.key_column_usage k
                JOIN information_schema.referential_constraints r
                  ON r.constraint_schema = k.constraint_schema AND r.table_name = k.table_name
                 AND r.constraint_name = k.constraint_name
                WHERE k.table_schema = DATABASE() AND k.table_name IN ('business_case','delivery_incident')
                  AND k.referenced_table_schema = DATABASE()
                  AND r.delete_rule = 'RESTRICT' AND r.update_rule = 'RESTRICT'
                GROUP BY k.table_name, k.constraint_name, k.referenced_table_name
                """, String.class)).containsExactlyInAnyOrder(
                "business_case.fk_business_case_creator:created_by_user_id->app_user.user_id",
                "delivery_incident.fk_delivery_incident_case:business_case_id->business_case.business_case_id",
                "delivery_incident.fk_delivery_incident_order:purchase_order_id->purchase_order.purchase_order_id",
                "delivery_incident.fk_delivery_incident_line_order:po_line_id,purchase_order_id->"
                        + "purchase_order_line.po_line_id,purchase_order_id");
    }

    @Test
    void flagsNullableSuffixesOnMandatoryForeignKeyIndexPrefixesForReview() {
        // A matching shape requires review. Metadata alone does not prove a skipped check.
        List<String> risks = jdbc.queryForList("""
                WITH mandatory AS (
                    SELECT k.table_schema, k.table_name, k.constraint_name, COUNT(*) AS width_fk,
                           GROUP_CONCAT(k.column_name ORDER BY k.ordinal_position) AS key_columns
                    FROM information_schema.key_column_usage k
                    JOIN information_schema.columns c USING (table_schema, table_name, column_name)
                    WHERE k.table_schema = DATABASE() AND k.referenced_table_name IS NOT NULL
                    GROUP BY k.table_schema, k.table_name, k.constraint_name
                    HAVING MAX(c.is_nullable) = 'NO'
                )
                SELECT CONCAT(m.table_name, '.', m.constraint_name, ':', s.index_name)
                FROM mandatory m
                JOIN information_schema.statistics s USING (table_schema, table_name)
                GROUP BY m.table_name, m.constraint_name, m.width_fk, m.key_columns, s.index_name
                HAVING GROUP_CONCAT(IF(s.seq_in_index <= m.width_fk, s.column_name, NULL)
                                    ORDER BY s.seq_in_index) = m.key_columns
                   AND SUM(s.seq_in_index > m.width_fk AND s.nullable = 'YES') > 0
                """, String.class);
        assertThat(risks).as("Review for MySQL #121438 exposure").isEmpty();
    }

    @AfterTransaction
    void verifyNoIncidentSurvivesEvenWithInvalidOrder() {
        if (caseId != null) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery_incident WHERE business_case_id = ?",
                    Long.class, caseId)).isZero();
        }
    }
}
