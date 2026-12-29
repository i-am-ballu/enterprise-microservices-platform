package com.resolveai.evidence;

import com.resolveai.incident.entity.DeliveryIncident;
import com.resolveai.incident.entity.DeliveryIncidentStatus;
import com.resolveai.procurement.entity.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import static com.resolveai.evidence.EvidenceRole.*;
import static com.resolveai.evidence.EvidenceSourceType.*;
import static com.resolveai.evidence.EvidenceValidityState.*;
import static org.assertj.core.api.Assertions.assertThat;

class EvidenceFoundationIntegrationTest extends EvidenceTestSupport {
    private Long observe(EvidenceSourceType type, Long id, EvidenceRole role, EvidenceValidityState state) {
        return refs.append(new EvidenceReference(incident, type, id.toString(), role, code, true, state));
    }

    private GoodsReceiptNote receipt(String number, int quantity, GoodsReceiptNote prior) {
        var note = new GoodsReceiptNote(order, number, prior == null ? 1 : 2, date,
                GoodsReceiptDocumentStatus.POSTED, true, code, creatorId, prior, null);
        em.persist(note);
        var entry = new GoodsReceiptLine(note, line, BigDecimal.valueOf(quantity), GoodsReceiptLineStatus.ACCEPTED, null);
        em.persist(entry);
        observe(GOODS_RECEIPT_NOTE, note.getGrnId(), RECEIPT_CONTEXT, VALID);
        observe(GOODS_RECEIPT_LINE, entry.getGrnLineId(), WAREHOUSE_RECEIPT, VALID);
        return note;
    }

    private SupplierConfirmation claim(int amount, SupplierConfirmation prior) {
        var source = new SupplierConfirmation(line, code, prior == null ? 1 : 2,
                SupplierConfirmationType.DELIVERY_CLAIM, BigDecimal.valueOf(amount), null, true, code, prior);
        em.persist(source);
        observe(SUPPLIER_CONFIRMATION, source.getConfirmationId(), SUPPLIER_DELIVERY_CLAIM, VALID);
        return source;
    }

    private void scenario() {
        refs.append(observation(incident));
        claim(1000, null);
        receipt(code, 700, null);
        var invoice = new ProcurementInvoice(order, code, date, null, null, code, true);
        em.persist(invoice);
        var billed = new ProcurementInvoiceLine(invoice, line, BigDecimal.valueOf(1000), null, null);
        em.persist(billed);
        observe(PROCUREMENT_INVOICE_LINE, billed.getProcurementInvoiceLineId(), INVOICE_CLAIM, VALID);
        var time = OffsetDateTime.parse("2026-01-15T12:00:00Z");
        var demand = new ProductionRequirement(line, BigDecimal.valueOf(900), time.plusDays(1), code, true);
        var stock = new InventorySnapshot(product, BigDecimal.valueOf(700), "KG", time, code, true);
        em.persist(demand);
        em.persist(stock);
        observe(PRODUCTION_REQUIREMENT, demand.getProductionRequirementId(), PRODUCTION_DEMAND, VALID);
        observe(INVENTORY_SNAPSHOT, stock.getInventorySnapshotId(), USABLE_INVENTORY, VALID);
    }

    @Test
    void preservesSeparateSources() {
        scenario();
        assertThat(refs.findByIncidentId(incident, 0, 100)).extracting(EvidenceReference::role)
                .containsExactlyInAnyOrder(ORDERED_QUANTITY, SUPPLIER_DELIVERY_CLAIM, RECEIPT_CONTEXT,
                        WAREHOUSE_RECEIPT, INVOICE_CLAIM, PRODUCTION_DEMAND, USABLE_INVENTORY);
        assertThat(count("""
                SELECT COUNT(*) FROM purchase_order_line p
                JOIN supplier_confirmation s USING (po_line_id)
                JOIN goods_receipt_line g USING (po_line_id)
                JOIN procurement_invoice_line i USING (po_line_id)
                WHERE p.po_line_id=? AND ordered_quantity=1000 AND confirmed_quantity=1000
                AND received_quantity=700 AND invoiced_quantity=1000
                """, line.getPoLineId())).isOne();
    }

    @Test
    void secondReceiptDoesNotResolveOrRewriteSources() {
        scenario();
        var original = refs.findByIncidentId(incident, 0, 100).stream().map(EvidenceReference::id).toList();
        receipt("second-" + code, 300, null);
        em.clear();
        assertThat(refs.findByIncidentId(incident, 0, 100)).hasSize(9)
                .extracting(EvidenceReference::id).containsAll(original);
        assertThat(em.find(DeliveryIncident.class, incident).getStatus()).isEqualTo(DeliveryIncidentStatus.OPEN);
        assertThat(count("SELECT COUNT(*) FROM procurement_invoice_line WHERE po_line_id=? AND invoiced_quantity=1000",
                line.getPoLineId())).isOne();
        assertThat(jdbc.queryForList("SELECT usable_quantity FROM inventory_snapshot WHERE product_id=?",
                BigDecimal.class, product.getProductId())).containsExactly(new BigDecimal("700.0000"));
    }

    @Test
    void demandAndStockRemainIndependent() {
        scenario();
        assertThat(count("SELECT COUNT(*) FROM production_requirement WHERE po_line_id=? AND required_quantity=900",
                line.getPoLineId())).isOne();
        assertThat(count("SELECT COUNT(*) FROM inventory_snapshot WHERE product_id=? AND usable_quantity=700",
                product.getProductId())).isOne();
    }

    @Test
    void claimRevisionsKeepDistinctIdentities() {
        var initial = claim(1000, null);
        var revised = claim(700, initial);
        verifySources(initial.getConfirmationId(), revised.getConfirmationId(), SUPPLIER_CONFIRMATION);
    }

    @Test
    void receiptReplacementsKeepBothDocuments() {
        var initial = receipt(code, 700, null);
        var revised = receipt(code, 600, initial);
        verifySources(initial.getGrnId(), revised.getGrnId(), GOODS_RECEIPT_NOTE);
    }

    private void verifySources(Long prior, Long next, EvidenceSourceType type) {
        em.clear();
        assertThat(refs.findByIncidentId(incident, 0, 100)).filteredOn(row -> row.sourceType() == type)
                .extracting(EvidenceReference::sourceRecordId).containsExactlyInAnyOrder(prior.toString(), next.toString());
    }

    @Test
    void historicalLineSurvivesMasterDeactivation() {
        Long id = refs.append(observation(incident));
        jdbc.update("UPDATE product SET active=0 WHERE product_id=?", product.getProductId());
        jdbc.update("UPDATE supplier SET active=0 WHERE supplier_id=?", supplier.getSupplierId());
        em.clear();
        var stored = refs.findById(id).orElseThrow();
        assertThat(stored.sourceLabel()).isEqualTo(code);
        var snapshot = em.find(PurchaseOrderLine.class, Long.parseLong(stored.sourceRecordId()));
        assertThat(snapshot.getUnitOfMeasure()).isEqualTo("KG");
        assertThat(snapshot.getProductCode()).isEqualTo(code);
    }

    @Test
    void repeatedObservationCreatesNoSecondReceipt() {
        var note = receipt(code, 700, null);
        observe(GOODS_RECEIPT_NOTE, note.getGrnId(), RECEIPT_CONTEXT, DUPLICATE);
        assertThat(refs.findBySource(GOODS_RECEIPT_NOTE, note.getGrnId().toString(), incident, 0, 100)).hasSize(2);
        assertThat(count("SELECT COUNT(*) FROM goods_receipt_line WHERE po_line_id=?", line.getPoLineId())).isOne();
    }

    @Test
    void preservesUncertainty() {
        var source = claim(1000, null);
        observe(SUPPLIER_CONFIRMATION, source.getConfirmationId(), SUPPLIER_DELIVERY_CLAIM, CONFLICTING);
        observe(SUPPLIER_CONFIRMATION, source.getConfirmationId(), SUPPLIER_DELIVERY_CLAIM, INSUFFICIENT);
        em.clear();
        assertThat(refs.findByIncidentId(incident, 0, 100)).extracting(EvidenceReference::validity)
                .containsExactlyInAnyOrder(VALID, CONFLICTING, INSUFFICIENT);
    }
}
