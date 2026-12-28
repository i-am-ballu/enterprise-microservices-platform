package com.resolveai.incident.repository;

import com.resolveai.incident.entity.BusinessCaseStatus;
import com.resolveai.incident.entity.DeliveryIncident;
import com.resolveai.incident.entity.DeliveryIncidentStatus;
import com.resolveai.procurement.entity.GoodsReceiptDocumentStatus;
import com.resolveai.procurement.entity.GoodsReceiptLine;
import com.resolveai.procurement.entity.GoodsReceiptLineStatus;
import com.resolveai.procurement.entity.GoodsReceiptNote;
import com.resolveai.procurement.entity.InventorySnapshot;
import com.resolveai.procurement.entity.ProcurementInvoice;
import com.resolveai.procurement.entity.ProcurementInvoiceLine;
import com.resolveai.procurement.entity.ProductionRequirement;
import com.resolveai.procurement.entity.SupplierConfirmation;
import com.resolveai.procurement.entity.SupplierConfirmationType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class IncidentEvidenceFoundationIntegrationTest extends IncidentTestSupport {
    private static final BigDecimal ORDERED = new BigDecimal("1000");

    private void receipt(String number, String amount) {
        var note = new GoodsReceiptNote(order, number, 1, date, GoodsReceiptDocumentStatus.POSTED,
                true, number, creatorId, null, null);
        em.persist(note);
        em.persist(new GoodsReceiptLine(note, line, new BigDecimal(amount), GoodsReceiptLineStatus.ACCEPTED, null));
    }

    private void invoice() {
        var header = new ProcurementInvoice(order, code, date, null, null, code, true);
        em.persist(header);
        em.persist(new ProcurementInvoiceLine(header, line, ORDERED, null, null));
    }

    private DeliveryIncident partialDelivery() {
        em.persist(new SupplierConfirmation(line, code, 1, SupplierConfirmationType.DELIVERY_CLAIM,
                ORDERED, null, true, code, null));
        receipt("First", "700");
        invoice();
        var observation = OffsetDateTime.parse("2026-01-15T12:00:00Z");
        em.persist(new ProductionRequirement(line, new BigDecimal("900"), observation.plusDays(1), code, true));
        em.persist(new InventorySnapshot(product, new BigDecimal("700"), "KG", observation, code, true));
        em.flush();
        assertThat(incidents.findByPurchaseOrderId(orderId)).isEmpty();
        return saveIncident(saveCase(), lineId);
    }

    private void verifyOpen(DeliveryIncident saved) {
        reload();
        var stored = incidents.findById(saved.getDeliveryIncidentId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(DeliveryIncidentStatus.OPEN);
        assertThat(stored.getResolvedAt()).isNull();
        assertThat(stored.getBusinessCase().getStatus()).isEqualTo(BusinessCaseStatus.OPEN);
        assertThat(stored.getBusinessCase().getCreatedByUserId()).isEqualTo(creatorId);
        assertThat(stored.getPoLineId()).isEqualTo(lineId);
        assertThat(stored.getPurchaseOrderId()).isEqualTo(orderId);
        assertThat(jdbc.queryForList("SELECT usable_quantity FROM inventory_snapshot WHERE product_id = ?",
                BigDecimal.class, product.getProductId())).containsExactly(new BigDecimal("700.0000"));
        assertThat(jdbc.queryForList("SELECT invoiced_quantity FROM procurement_invoice_line WHERE po_line_id = ?",
                BigDecimal.class, lineId)).containsExactly(new BigDecimal("1000.0000"));
    }

    @Test
    void explicitlyRecordsIncidentAlongsideIndependentSources() {
        verifyOpen(partialDelivery());
        assertThat(jdbc.queryForObject("SELECT ordered_quantity FROM purchase_order_line WHERE po_line_id = ?",
                BigDecimal.class, lineId)).isEqualByComparingTo("1000");
        assertThat(jdbc.queryForObject("SELECT confirmed_quantity FROM supplier_confirmation WHERE po_line_id = ?",
                BigDecimal.class, lineId)).isEqualByComparingTo("1000");
        assertThat(jdbc.queryForObject("SELECT received_quantity FROM goods_receipt_line WHERE po_line_id = ?",
                BigDecimal.class, lineId)).isEqualByComparingTo("700");
        assertThat(jdbc.queryForObject("SELECT required_quantity FROM production_requirement WHERE po_line_id = ?",
                BigDecimal.class, lineId)).isEqualByComparingTo("900");
    }

    @Test
    void additionalReceiptDoesNotResolveOrChangeStockOrBilling() {
        var saved = partialDelivery();
        verifyOpen(saved);
        receipt("Second", "300");
        verifyOpen(saved);
        assertThat(incidents.findByPurchaseOrderId(orderId)).hasSize(1);
        assertThat(jdbc.queryForList("""
                SELECT received_quantity FROM goods_receipt_line WHERE po_line_id = ? ORDER BY grn_line_id
                """, BigDecimal.class, lineId)).containsExactly(new BigDecimal("700.0000"), new BigDecimal("300.0000"));
    }

    @Test
    void completeDeliveryHasNoImplicitIncident() {
        receipt("Complete", "1000");
        invoice();
        reload();
        assertThat(incidents.findByPurchaseOrderId(orderId)).isEmpty();
        assertThat(cases.existsByCaseNumber(code)).isFalse();
    }

    @Test
    void preservesHistoryAfterParentDeactivation() {
        var saved = partialDelivery();
        reload();
        jdbc.update("UPDATE app_user SET active = 0 WHERE user_id = ?", creatorId);
        jdbc.update("UPDATE supplier SET active = 0 WHERE supplier_id = ?", supplier.getSupplierId());
        jdbc.update("UPDATE product SET active = 0 WHERE product_id = ?", product.getProductId());
        verifyOpen(saved);
    }
}
