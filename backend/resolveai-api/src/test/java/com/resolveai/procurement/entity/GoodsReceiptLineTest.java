package com.resolveai.procurement.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.resolveai.procurement.entity.GoodsReceiptLineStatus.ACCEPTED;
import static com.resolveai.procurement.entity.GoodsReceiptLineStatus.POSTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class GoodsReceiptLineTest {

    private final LocalDate date = LocalDate.of(2026, 1, 15);
    private final Supplier supplier = new Supplier("S", "Supplier", true, false);
    private final Product product = new Product("P", "Part", "EA", true, false);
    private final PurchaseOrder order = new PurchaseOrder("PO", supplier, 1L, date, false);
    private final PurchaseOrderLine line = new PurchaseOrderLine(order, 1, product, BigDecimal.TEN);
    private final GoodsReceiptNote note = new GoodsReceiptNote(order, "A", 1, date,
            GoodsReceiptDocumentStatus.POSTED, false, "Source", 1L, null, null);

    @ParameterizedTest
    @EnumSource(GoodsReceiptLineStatus.class)
    void validatesZeroAndPreservesPositiveSourceQuantities(GoodsReceiptLineStatus status) {
        if (status == ACCEPTED || status == POSTED) {
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new GoodsReceiptLine(note, line, BigDecimal.ZERO, status, null));
        } else {
            assertThat(new GoodsReceiptLine(note, line, BigDecimal.ZERO, status, null).getReceivedQuantity())
                    .isEqualTo(new BigDecimal("0.0000"));
        }
        assertThat(new GoodsReceiptLine(note, line, BigDecimal.ONE, status, null).getLineStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0001", "12.34000", "999999999999999.9999"})
    void keepsExactQuantityAndPoSnapshot(String input) {
        product.deactivate();
        var receipt = new GoodsReceiptLine(note, line, new BigDecimal(input), POSTED, " Line A ");
        assertThat(receipt.getReceivedQuantity()).isEqualByComparingTo(input).hasScaleOf(4);
        assertThat(receipt.getSourceLineReference()).isEqualTo("Line A");
        assertThat(receipt.getPurchaseOrderLine().getUnitOfMeasure()).isEqualTo("EA");
        assertThat(receipt.getPurchaseOrder()).isSameAs(order);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0.00001", "1.23456", "1000000000000000"})
    void rejectsInvalidQuantitiesForAllStatuses(String input) {
        for (var status : GoodsReceiptLineStatus.values()) {
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new GoodsReceiptLine(note, line, new BigDecimal(input), status, null));
        }
    }

    @Test
    void rejectsMissingFieldsAndUnrelatedOrder() {
        var other = new PurchaseOrder("Other", supplier, 1L, date, false);
        var unrelated = new PurchaseOrderLine(other, 1, product, BigDecimal.TEN);
        assertThatIllegalArgumentException().isThrownBy(() -> new GoodsReceiptLine(note, unrelated, BigDecimal.ONE, POSTED, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new GoodsReceiptLine(null, line, BigDecimal.ONE, POSTED, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new GoodsReceiptLine(note, null, BigDecimal.ONE, POSTED, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new GoodsReceiptLine(note, line, null, POSTED, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new GoodsReceiptLine(note, line, BigDecimal.ONE, null, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new GoodsReceiptLine(note, line, BigDecimal.ONE, POSTED, " "));
    }
}
