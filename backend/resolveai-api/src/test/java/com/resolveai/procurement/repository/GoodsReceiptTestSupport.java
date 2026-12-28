package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.GoodsReceiptLine;
import com.resolveai.procurement.entity.GoodsReceiptLineStatus;
import com.resolveai.procurement.entity.GoodsReceiptNote;
import com.resolveai.procurement.entity.PurchaseOrder;
import com.resolveai.procurement.entity.PurchaseOrderLine;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

import java.math.BigDecimal;
import java.sql.SQLException;

import static com.resolveai.procurement.entity.GoodsReceiptDocumentStatus.POSTED;
import static org.assertj.core.api.Assertions.assertThat;

abstract class GoodsReceiptTestSupport extends PurchaseOrderTestSupport {

    @Autowired
    GoodsReceiptNoteRepository notes;

    @Autowired
    GoodsReceiptLineRepository lines;

    PurchaseOrder order;
    PurchaseOrderLine poLine;

    @BeforeEach
    void prepareOrder() {
        order = saveOrder(code);
        poLine = new PurchaseOrderLine(order, 1, product, new BigDecimal("1000"));
        em.persist(poLine);
        em.flush();
    }

    // Constraint evaluation order may vary. Require the exact MySQL error and corresponding link.
    static void assertZeroLinkRejected(DataAccessException ex, String relationship) {
        assertThat(ex.getMostSpecificCause()).isInstanceOfSatisfying(SQLException.class, sql -> {
            assertThat(sql.getErrorCode()).isIn(3819, 1452);
            String constraint = sql.getErrorCode() == 3819
                    ? "chk_grn_" + relationship + "_positive" : "fk_grn_" + relationship;
            assertThat(sql.getMessage()).containsPattern("\\b" + constraint + "\\b");
        });
    }

    GoodsReceiptNote saveNote(String number, int revision, GoodsReceiptNote prior, GoodsReceiptNote canonical) {
        return notes.save(new GoodsReceiptNote(order, number, revision, date, POSTED, true,
                "Archive/" + number, creatorId, prior, canonical));
    }

    GoodsReceiptLine saveLine(GoodsReceiptNote note, String quantity) {
        return lines.save(new GoodsReceiptLine(note, poLine, new BigDecimal(quantity), GoodsReceiptLineStatus.ACCEPTED, null));
    }
}
