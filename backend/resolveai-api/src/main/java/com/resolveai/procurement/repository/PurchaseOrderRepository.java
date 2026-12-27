package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.PurchaseOrder;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface PurchaseOrderRepository extends Repository<PurchaseOrder, Long> {

    Optional<PurchaseOrder> findById(Long purchaseOrderId);

    Optional<PurchaseOrder> findByPoNumber(String poNumber);

    boolean existsByPoNumber(String poNumber);

    <S extends PurchaseOrder> S save(S order);
}
