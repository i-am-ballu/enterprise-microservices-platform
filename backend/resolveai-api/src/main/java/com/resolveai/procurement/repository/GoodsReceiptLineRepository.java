package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.GoodsReceiptLine;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface GoodsReceiptLineRepository extends Repository<GoodsReceiptLine, Long> {

    Optional<GoodsReceiptLine> findById(Long grnLineId);

    List<GoodsReceiptLine> findByGoodsReceiptNote_GrnIdOrderByGrnLineIdAsc(Long grnId);

    List<GoodsReceiptLine> findByPurchaseOrderLine_PoLineIdOrderByGrnLineIdAsc(Long poLineId);

    <S extends GoodsReceiptLine> S save(S line);
}
