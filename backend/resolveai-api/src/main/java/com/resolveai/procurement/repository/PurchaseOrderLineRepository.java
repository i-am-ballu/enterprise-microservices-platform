package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.PurchaseOrderLine;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface PurchaseOrderLineRepository extends Repository<PurchaseOrderLine, Long> {

    Optional<PurchaseOrderLine> findById(Long poLineId);

    List<PurchaseOrderLine> findAllByPurchaseOrder_PurchaseOrderIdOrderByLineNumberAsc(Long purchaseOrderId);

    Optional<PurchaseOrderLine> findByPurchaseOrder_PurchaseOrderIdAndLineNumber(Long purchaseOrderId, int lineNumber);

    <S extends PurchaseOrderLine> S save(S line);
}
