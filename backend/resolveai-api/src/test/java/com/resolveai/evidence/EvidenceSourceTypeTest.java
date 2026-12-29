package com.resolveai.evidence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import static com.resolveai.evidence.EvidenceRole.*;
import static com.resolveai.evidence.EvidenceSourceType.*;
import static com.resolveai.evidence.EvidenceValidityState.*;
import static org.assertj.core.api.Assertions.*;

class EvidenceSourceTypeTest {
    @ParameterizedTest
    @CsvSource({
        "PURCHASE_ORDER,ORDER_CONTEXT",
        "PURCHASE_ORDER_LINE,ORDERED_QUANTITY",
        "SUPPLIER_CONFIRMATION,SUPPLIER_DELIVERY_CLAIM",
        "SUPPLIER_CONFIRMATION,SUPPLIER_DELIVERY_COMMITMENT",
        "GOODS_RECEIPT_NOTE,RECEIPT_CONTEXT",
        "GOODS_RECEIPT_LINE,WAREHOUSE_RECEIPT",
        "PROCUREMENT_INVOICE,INVOICE_CLAIM",
        "PROCUREMENT_INVOICE_LINE,INVOICE_CLAIM",
        "INVENTORY_SNAPSHOT,USABLE_INVENTORY",
        "PRODUCTION_REQUIREMENT,PRODUCTION_DEMAND"
    })
    void supported(EvidenceSourceType type, EvidenceRole role) {
        var ref = new EvidenceReference(1L, type, "1", role, "Source", false, VALID);
        assertThat(ref.role()).isEqualTo(role);
        assertThat(ref.sourceType()).isEqualTo(type);
    }

    @ParameterizedTest
    @CsvSource({"SUPPLIER_CONFIRMATION,WAREHOUSE_RECEIPT", "PROCUREMENT_INVOICE,ORDERED_QUANTITY",
            "GOODS_RECEIPT_NOTE,WAREHOUSE_RECEIPT", "INVENTORY_SNAPSHOT,PRODUCTION_DEMAND"})
    void incompatible(EvidenceSourceType type, EvidenceRole role) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new EvidenceReference(1L, type, "1", role, "Source", true, VALID));
    }

    @Test
    void catalog() {
        assertThat(EvidenceSourceType.values()).hasSize(9).allMatch(t -> t.name().length() <= 40);
        assertThat(EvidenceRole.values()).hasSize(9).allMatch(r -> r.name().length() <= 40);
        assertThat(EvidenceValidityState.values()).extracting(Enum::name).containsExactlyInAnyOrder(
                "VALID", "INVALID", "UNASSESSED", "DUPLICATE", "SUPERSEDED", "CONFLICTING", "INSUFFICIENT");
        int pairs = 0;
        for (var type : EvidenceSourceType.values()) {
            for (var role : EvidenceRole.values()) {
                if (type.supports(role)) pairs++;
            }
        }
        assertThat(pairs).isEqualTo(10);
    }
}
