package com.resolveai.procurement.repository;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.context.transaction.TestTransaction;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/** Opt-in with -Dtest=GrnZeroReferenceDiagnosticIT. Never commit a probe row. */
@Rollback
class GrnZeroReferenceDiagnosticIT extends GoodsReceiptTestSupport {

    @ParameterizedTest
    @ValueSource(strings = {"supersedes", "duplicate"})
    void probe(String relationship) {
        assertThat(TestTransaction.isActive()).isTrue();
        assertThat(TestTransaction.isFlaggedForRollback()).isTrue();
        var session = jdbc.queryForMap("""
                SELECT DATABASE() AS db, VERSION() AS version, CONNECTION_ID() AS connection_id,
                       @@session.sql_mode AS sql_mode, @@session.foreign_key_checks AS fk_checks,
                       @@global.foreign_key_checks AS global_fk_checks, @@session.autocommit AS autocommit
                """);
        var nativeFk = jdbc.queryForList("SHOW VARIABLES LIKE 'innodb_native_foreign_keys'");
        System.out.printf("GRN probe %s session=%s nativeFk=%s%n", relationship, session, nativeFk);
        assertThat(session.get("db")).isEqualTo("resolveai_test_db");
        assertThat(jdbc.queryForObject("SELECT @@session.foreign_key_checks", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT @@session.autocommit", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM goods_receipt_note WHERE grn_id = 0", Long.class))
                .as("No existing zero target").isZero();

        var target = saveNote("A", 1, null, null);
        em.flush();
        Long supplierId = supplier.getSupplierId();
        Long orderId = order.getPurchaseOrderId();
        Long prior = relationship.equals("supersedes") ? 0L : null;
        Long canonical = relationship.equals("duplicate") ? 0L : null;
        var echo = jdbc.queryForMap("SELECT CAST(? AS SIGNED) AS prior_id, CAST(? AS SIGNED) AS canonical_id",
                prior, canonical);
        System.out.printf("GRN probe %s fixture=%d supplier=%d order=%d JDBC inputs=(%s,%s) server echo=%s%n",
                relationship, target.getGrnId(), supplierId, orderId, prior, canonical, echo);
        try {
            // Original JdbcTemplate argument order. No explicit grn_id or generated-key options.
            jdbc.update("""
                    INSERT INTO goods_receipt_note (supplier_id, purchase_order_id, source_grn_number,
                        document_revision, receipt_date, document_status, supersedes_grn_id, duplicate_of_grn_id,
                        is_simulated, source_reference, recorded_by_user_id)
                    VALUES (?, ?, 'B', ?, ?, ?, ?, ?, 1, 'Archive/B', ?)
                    """, supplierId, orderId, 1, date, "POSTED", prior, canonical, creatorId);
        } catch (DataAccessException ex) {
            assertZeroLinkRejected(ex, relationship);
            SQLException sql = (SQLException) ex.getMostSpecificCause();
            System.out.printf("GRN probe %s rejected SQLState=%s vendorCode=%d%n",
                    relationship, sql.getSQLState(), sql.getErrorCode());
            assertThat(echo).containsEntry("prior_id", prior).containsEntry("canonical_id", canonical);
            return;
        }

        var stored = jdbc.queryForMap("""
                SELECT g.grn_id, g.supplier_id, g.purchase_order_id, g.supersedes_grn_id, g.duplicate_of_grn_id,
                       LAST_INSERT_ID() AS generated_id, CONNECTION_ID() AS connection_id,
                       CASE WHEN g.supersedes_grn_id IS NULL AND g.duplicate_of_grn_id IS NULL THEN 'NULL_LINK'
                            WHEN g.grn_id = COALESCE(g.supersedes_grn_id, g.duplicate_of_grn_id) THEN 'SELF_REFERENCE'
                            WHEN parent.grn_id IS NULL THEN 'ORPHAN'
                            ELSE 'RESOLVED_PARENT' END AS outcome
                FROM goods_receipt_note g
                LEFT JOIN goods_receipt_note parent
                  ON parent.grn_id = COALESCE(g.supersedes_grn_id, g.duplicate_of_grn_id)
                 AND parent.supplier_id = g.supplier_id AND parent.purchase_order_id = g.purchase_order_id
                WHERE g.supplier_id = ? AND g.purchase_order_id = ?
                  AND g.source_grn_number = 'B' AND g.document_revision = 1
                """, supplierId, orderId);
        System.out.printf("GRN probe %s accepted stored=%s%n", relationship, stored);
        assertThat(stored.get("connection_id")).isEqualTo(session.get("connection_id"));
        fail("Unexpected accepted %s zero link: %s", relationship, stored);
    }

    @AfterTransaction
    void verifyRollback() {
        if (order == null) return;
        Long id = order.getPurchaseOrderId();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM goods_receipt_note WHERE purchase_order_id = ?",
                Long.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE purchase_order_id = ?",
                Long.class, id)).isZero();
        System.out.printf("GRN probe rollback verified for order=%d%n", id);
    }
}
