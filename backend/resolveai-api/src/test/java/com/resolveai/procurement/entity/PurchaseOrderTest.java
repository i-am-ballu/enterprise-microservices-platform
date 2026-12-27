package com.resolveai.procurement.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PurchaseOrderTest {

    private final Supplier supplier = new Supplier("S", "Supplier", true, true);
    private final LocalDate date = LocalDate.of(2026, 1, 1);

    @Test
    void normalizesNumberAndPreservesBusinessDateAndCreator() {
        var order = new PurchaseOrder("  po-i  ", supplier, 7L, date, true);
        assertThat(order.getPoNumber()).isEqualTo("PO-I");
        assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.OPEN);
        assertThat(order.getSupplier()).isSameAs(supplier);
        assertThat(order.getOrderedAt()).isEqualTo(date);
        assertThat(order.getCreatedByUserId()).isEqualTo(7L);
        assertThat(order.isSimulated()).isTrue();
        assertThat(order.getCreatedAt()).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsMissingNumber(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrder(value, supplier, 1L, date, true));
    }

    @Test
    void checksNormalizedLength() {
        String limit = "a".repeat(50);
        assertThat(new PurchaseOrder(limit, supplier, 1L, date, true).getPoNumber()).hasSize(50);
        assertThatIllegalArgumentException().isThrownBy(() ->
                new PurchaseOrder("a".repeat(49) + "ß", supplier, 1L, date, true));
    }

    @Test
    void requiresCreatorAndDate() {
        for (Long id : new Long[]{null, 0L, -1L}) {
            assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrder("PO", supplier, id, date, true));
        }
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrder("PO", supplier, 1L, null, true));
    }

    @Test
    void requiresActiveSupplierInSameContext() {
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrder("PO", null, 1L, date, true));
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrder("PO", supplier, 1L, date, false));
        supplier.deactivate();
        assertThatIllegalArgumentException().isThrownBy(() -> new PurchaseOrder("PO", supplier, 1L, date, true));
    }
}
