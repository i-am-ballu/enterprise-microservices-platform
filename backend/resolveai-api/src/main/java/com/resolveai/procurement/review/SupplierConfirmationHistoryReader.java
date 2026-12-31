package com.resolveai.procurement.review;

import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.Statement;
import com.resolveai.procurement.entity.SupplierConfirmationType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Repository
class SupplierConfirmationHistoryReader {
    private final JdbcTemplate jdbc;

    SupplierConfirmationHistoryReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Row(long line, SupplierConfirmationType type, String reference, boolean validContext, Statement value) {}

    List<Row> read(long order) {
        return jdbc.query("""
                SELECT c.*, (c.supplier_id=p.supplier_id AND c.is_simulated=p.is_simulated
                    AND s.is_simulated=p.is_simulated) AS valid_context
                FROM supplier_confirmation c
                JOIN purchase_order p ON p.purchase_order_id=c.purchase_order_id
                JOIN supplier s ON s.supplier_id=p.supplier_id
                WHERE c.purchase_order_id=?
                """, (rs, n) -> {
            var promise = rs.getObject("promised_at", LocalDateTime.class);
            return new Row(rs.getLong("po_line_id"),
                    SupplierConfirmationType.valueOf(rs.getString("confirmation_type")),
                    rs.getString("supplier_reference"), rs.getBoolean("valid_context"),
                    new Statement(rs.getLong("confirmation_id"), rs.getInt("document_revision"),
                            rs.getObject("supersedes_confirmation_id", Long.class),
                            rs.getBigDecimal("confirmed_quantity"),
                            promise == null ? null : promise.toInstant(ZoneOffset.UTC)));
        }, order);
    }
}
