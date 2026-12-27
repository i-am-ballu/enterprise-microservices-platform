package com.resolveai.procurement.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PurchaseOrderLineTest {

    private final PurchaseOrder order = new PurchaseOrder("PO", new Supplier("S", "Supplier", true, false),
            1L, LocalDate.of(2026, 1, 1), false);
    private final Product product = new Product("p1", "Part", "kg", true, false);

    @Test
    void snapshotsSelectedProduct() {
        var line = new PurchaseOrderLine(order, 2, product, BigDecimal.ONE);
        assertThat(line.getPurchaseOrder()).isSameAs(order);
        assertThat(line.getProduct()).isSameAs(product);
        assertThat(line.getLineNumber()).isEqualTo(2);
        assertThat(line.getProductCode()).isEqualTo("P1");
        assertThat(line.getDescription()).isEqualTo("Part");
        assertThat(line.getUnitOfMeasure()).isEqualTo("KG");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0001", "1.23000", "999999999999999.9999", "1E+14"})
    void acceptsExactlyRepresentableValues(String input) {
        var quantity = new PurchaseOrderLine(order, 1, product, new BigDecimal(input)).getOrderedQuantity();
        assertThat(quantity).isEqualByComparingTo(input).hasScaleOf(4);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.00001", "1.23456", "1000000000000000", "1E+1000000"})
    void rejectsOutOfRangeOrInexactQuantities(String input) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new PurchaseOrderLine(order, 1, product, new BigDecimal(input)));
    }

    @Test
    void requiresParentProductQuantityAndPositiveLineNumber() {
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrderLine(null, 1, product, BigDecimal.ONE));
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrderLine(order, 1, null, BigDecimal.ONE));
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrderLine(order, 1, product, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrderLine(order, 0, product, BigDecimal.ONE));
    }

    @Test
    void rejectsInactiveOrMismatchedProduct() {
        var simulated = new Product("P2", "Part", "kg", true, true);
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrderLine(order, 1, simulated, BigDecimal.ONE));
        product.deactivate();
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrderLine(order, 1, product, BigDecimal.ONE));
    }
}
