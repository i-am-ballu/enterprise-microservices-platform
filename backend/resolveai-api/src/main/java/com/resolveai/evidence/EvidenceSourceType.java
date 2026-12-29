package com.resolveai.evidence;

import java.util.Set;

enum EvidenceSourceType {
    PURCHASE_ORDER(EvidenceRole.ORDER_CONTEXT),
    PURCHASE_ORDER_LINE(EvidenceRole.ORDERED_QUANTITY),
    SUPPLIER_CONFIRMATION(EvidenceRole.SUPPLIER_DELIVERY_CLAIM, EvidenceRole.SUPPLIER_DELIVERY_COMMITMENT),
    GOODS_RECEIPT_NOTE(EvidenceRole.RECEIPT_CONTEXT),
    GOODS_RECEIPT_LINE(EvidenceRole.WAREHOUSE_RECEIPT),
    PROCUREMENT_INVOICE(EvidenceRole.INVOICE_CLAIM),
    PROCUREMENT_INVOICE_LINE(EvidenceRole.INVOICE_CLAIM),
    INVENTORY_SNAPSHOT(EvidenceRole.USABLE_INVENTORY),
    PRODUCTION_REQUIREMENT(EvidenceRole.PRODUCTION_DEMAND);

    private final Set<EvidenceRole> roles;

    EvidenceSourceType(EvidenceRole... roles) {
        this.roles = Set.of(roles);
    }

    boolean supports(EvidenceRole role) {
        return role != null && roles.contains(role);
    }
}
