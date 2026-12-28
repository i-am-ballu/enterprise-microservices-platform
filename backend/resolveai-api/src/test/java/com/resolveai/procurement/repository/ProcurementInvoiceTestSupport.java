package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.ProcurementInvoice;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.transaction.AfterTransaction;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

abstract class ProcurementInvoiceTestSupport extends GoodsReceiptTestSupport {
    @Autowired
    ProcurementInvoiceRepository invoices;

    @Autowired
    ProcurementInvoiceLineRepository invoiceLines;

    ProcurementInvoice saveInvoice(String source) {
        return invoices.save(new ProcurementInvoice(order, " Inv / A ", date, null, null, source, true));
    }

    static void expectConstraint(int error, String constraint, Runnable insert) {
        var failure = catchThrowableOfType(DataAccessException.class, insert::run);
        assertThat(failure).isNotNull();
        assertThat(failure.getMostSpecificCause()).isInstanceOfSatisfying(SQLException.class, sql -> {
            assertThat(sql.getErrorCode()).isEqualTo(error);
            assertThat(sql.getMessage()).containsPattern("\\b" + constraint + "\\b");
        });
    }

    @AfterTransaction
    void verifyInvoiceRollback() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM procurement_invoice WHERE purchase_order_id = ?",
                Integer.class, order.getPurchaseOrderId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM procurement_invoice_line WHERE purchase_order_id = ?",
                Integer.class, order.getPurchaseOrderId())).isZero();
    }
}
