package com.resolveai.incident.repository;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.context.transaction.TestTransaction;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/** Opt-in reproduction of directOrderKeyAppliesEvenWithoutLine, outside the standard suite. */
@Rollback
class IncidentOrderReferenceDiagnosticIT extends IncidentTestSupport {
    private static final String FK = "fk_delivery_incident_order";
    private static final String CHECK = "chk_delivery_incident_order_positive";
    private Long caseId;

    @ParameterizedTest(name = "PO-wide reference {0}")
    @ValueSource(longs = {0, Long.MAX_VALUE, 1_000_000_000L})
    void probe(long requestedOrder) {
        assertThat(TestTransaction.isActive()).isTrue();
        assertThat(TestTransaction.isFlaggedForRollback()).isTrue();
        var session = jdbc.queryForMap("""
                SELECT DATABASE() AS db, CURRENT_USER() AS account_name, VERSION() AS server_version,
                       CONNECTION_ID() AS connection_id, @@session.sql_mode AS sql_mode,
                       @@session.foreign_key_checks AS session_fk, @@global.foreign_key_checks AS global_fk,
                       @@session.autocommit AS autocommit
                """);
        System.out.printf("Incident probe requested=%d session=%s nativeFk=%s%n", requestedOrder, session,
                jdbc.queryForList("SHOW VARIABLES LIKE 'innodb_native_foreign_keys'"));
        assertThat(session.get("db")).isEqualTo("resolveai_test_db");
        assertThat(jdbc.queryForObject("SELECT @@session.autocommit", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT @@session.foreign_key_checks", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT @@global.foreign_key_checks", Integer.class)).isOne();
        System.out.printf("Incident probe live DDL=%s%n", jdbc.queryForMap("SHOW CREATE TABLE delivery_incident"));
        var keys = jdbc.queryForList("""
                SELECT CONCAT(constraint_name, ':', column_name, '->', referenced_table_name, '.', referenced_column_name)
                FROM information_schema.key_column_usage
                WHERE table_schema = DATABASE() AND table_name = 'delivery_incident'
                  AND constraint_name IN ('fk_delivery_incident_order', 'fk_delivery_incident_line_order')
                ORDER BY constraint_name, ordinal_position
                """, String.class);
        System.out.printf("Incident probe live keys=%s%n", keys);
        assertThat(keys).containsExactly(
                "fk_delivery_incident_line_order:po_line_id->purchase_order_line.po_line_id",
                "fk_delivery_incident_line_order:purchase_order_id->purchase_order_line.purchase_order_id",
                "fk_delivery_incident_order:purchase_order_id->purchase_order.purchase_order_id");

        var parent = saveCase();
        em.flush();
        caseId = parent.getBusinessCaseId();
        assertThat(caseId).isPositive();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM business_case WHERE business_case_id = ?",
                Long.class, caseId)).isOne();
        Long scope = null;
        Object[] inputs = {caseId, requestedOrder, scope, "PARTIAL_DELIVERY", "OPEN", "UNASSESSED",
                LocalDateTime.parse("2026-02-01T12:34:56.123"), null, null};
        var echo = jdbc.queryForMap("""
                SELECT CAST(? AS SIGNED) AS case_id, CAST(? AS SIGNED) AS po_id,
                       CAST(? AS SIGNED) AS line_id, CONNECTION_ID() AS connection_id
                """, caseId, requestedOrder, scope);
        var count = jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE purchase_order_id = ?",
                Long.class, requestedOrder);
        System.out.printf("Incident probe fixturePO=%d fixtureLine=%d inputs=%s echo=%s matchingOrders=%d%n",
                orderId, lineId, Arrays.toString(inputs), echo, count);
        assertThat(echo).containsEntry("case_id", caseId).containsEntry("po_id", requestedOrder)
                .containsEntry("line_id", null).containsEntry("connection_id", session.get("connection_id"));
        assertThat(count).as("Requested order must be absent").isZero();

        int affected;
        try {
            // Match the original nine JdbcTemplate bindings, including the untyped null PO line.
            affected = jdbc.update("""
                    INSERT INTO delivery_incident (business_case_id, purchase_order_id, po_line_id,
                        incident_type, status, priority, detected_at, resolved_at, resolution_summary)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, inputs);
        } catch (DataAccessException failure) {
            assertThat(failure.getMostSpecificCause()).isInstanceOf(SQLException.class);
            var sql = (SQLException) failure.getMostSpecificCause();
            boolean zeroCheck = requestedOrder == 0 && sql.getErrorCode() == 3819;
            String expected = zeroCheck ? CHECK : FK;
            System.out.printf("Incident probe requested=%d rejected SQLState=%s vendorCode=%d expectedConstraint=%s%n",
                    requestedOrder, sql.getSQLState(), sql.getErrorCode(), expected);
            assertThat(sql.getErrorCode()).isEqualTo(zeroCheck ? 3819 : 1452);
            assertThat(sql.getMessage()).containsPattern("\\b" + expected + "\\b");
            System.out.printf("Incident probe confirmed constraint=%s%n", expected);
            return;
        }

        System.out.printf("Incident probe requested=%d update returned normally affected=%d%n", requestedOrder, affected);
        var rows = jdbc.queryForList("""
                SELECT i.delivery_incident_id, i.business_case_id, i.purchase_order_id, i.po_line_id,
                       LAST_INSERT_ID() AS generated_id, CONNECTION_ID() AS connection_id,
                       p.purchase_order_id AS matched_parent,
                       IF(p.purchase_order_id IS NULL, 'ORPHAN', 'PARENT_FOUND') AS outcome
                FROM delivery_incident i LEFT JOIN purchase_order p ON p.purchase_order_id = i.purchase_order_id
                WHERE i.business_case_id = ? OR i.delivery_incident_id = LAST_INSERT_ID()
                """, caseId);
        System.out.printf("Incident probe requested=%d stored=%s%n", requestedOrder, rows);
        fail("Expected invalid PO reference %d to be rejected, affected=%d stored=%s", requestedOrder, affected, rows);
    }

    @AfterTransaction
    void verifyProbeRollback() {
        if (caseId == null) {
            return;
        }
        // The superclass checks the valid fixture order, which differs from the attempted order.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery_incident WHERE business_case_id = ?",
                Long.class, caseId)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM business_case WHERE business_case_id = ?",
                Long.class, caseId)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE purchase_order_id = ?",
                Long.class, orderId)).isZero();
        System.out.printf("Incident probe rollback verified case=%d fixturePO=%d%n", caseId, orderId);
    }
}
