package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.InventorySnapshot;
import com.resolveai.procurement.entity.ProcurementInvoiceLine;
import com.resolveai.procurement.entity.PurchaseOrderStatus;
import com.resolveai.procurement.entity.SupplierConfirmation;
import com.resolveai.procurement.entity.SupplierConfirmationType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionEvidenceIntegrationTest extends ProductionEvidenceTestSupport {
    @Test
    void independentStockReportsPreserveReceiptClaimInvoiceAndDemandHistory() {
        var thousand = new BigDecimal("1000");
        var claim = new SupplierConfirmation(poLine, code, 1, SupplierConfirmationType.DELIVERY_CLAIM,
                thousand, null, true, code, null);
        em.persist(claim);
        var first = saveLine(saveNote("First", 1, null, null), "700");
        var billed = invoiceLines.save(new ProcurementInvoiceLine(saveInvoice(code), poLine, thousand, null, null));
        var requirement = demand("900", at.plusDays(2));
        reload();
        Long id = product.getProductId();
        assertThat(snapshots.findHistoryByProductAndContext(id, true)).isEmpty();
        var opening = stock("700", at);
        reload();
        var last = saveLine(saveNote("Last", 1, null, null), "300");
        reload();
        assertThat(snapshots.findHistoryByProductAndContext(id, true)).extracting(InventorySnapshot::getUsableQuantity)
                .containsExactly(new BigDecimal("700.0000"));
        var closing = stock("1000", at.plusDays(1));
        reload();
        var history = snapshots.findHistoryByProductAndContext(id, true);
        assertThat(history).extracting(InventorySnapshot::getInventorySnapshotId)
                .containsExactly(opening.getInventorySnapshotId(), closing.getInventorySnapshotId());
        assertThat(history).extracting(InventorySnapshot::getUsableQuantity)
                .containsExactly(new BigDecimal("700.0000"), new BigDecimal("1000.0000"));
        assertThat(em.find(SupplierConfirmation.class, claim.getConfirmationId()).getConfirmedQuantity())
                .isEqualByComparingTo(thousand);
        assertThat(lines.findById(first.getGrnLineId()).orElseThrow().getReceivedQuantity()).isEqualByComparingTo("700");
        assertThat(lines.findById(last.getGrnLineId()).orElseThrow().getReceivedQuantity()).isEqualByComparingTo("300");
        assertThat(invoiceLines.findById(billed.getProcurementInvoiceLineId()).orElseThrow().getInvoicedQuantity())
                .isEqualByComparingTo(thousand);
        var stored = requirements.findById(requirement.getProductionRequirementId()).orElseThrow();
        assertThat(stored.getRequiredQuantity()).isEqualByComparingTo("900");
        assertThat(stored.getPurchaseOrderLine().getOrderedQuantity()).isEqualByComparingTo(thousand);
        assertThat(stored.getPurchaseOrderLine().getPurchaseOrder().getStatus()).isEqualTo(PurchaseOrderStatus.OPEN);
    }
}
