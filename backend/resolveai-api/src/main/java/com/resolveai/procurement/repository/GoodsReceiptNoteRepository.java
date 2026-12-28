package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.GoodsReceiptNote;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface GoodsReceiptNoteRepository extends Repository<GoodsReceiptNote, Long> {

    Optional<GoodsReceiptNote> findById(Long grnId);

    @Query("""
            select g from GoodsReceiptNote g
            where g.supplier.supplierId = ?1 and g.sourceGrnNumber = ?2 and g.documentRevision = ?3
            """)
    Optional<GoodsReceiptNote> findByDocumentIdentity(Long supplierId, String sourceGrnNumber, int revision);

    boolean existsBySupplier_SupplierIdAndSourceGrnNumberAndDocumentRevision(
            Long supplierId, String sourceGrnNumber, int revision);

    List<GoodsReceiptNote> findByPurchaseOrder_PurchaseOrderIdOrderByRecordedAtAscGrnIdAsc(Long orderId);

    Optional<GoodsReceiptNote> findBySupersedes_GrnId(Long grnId);

    boolean existsBySupersedes_GrnId(Long grnId);

    List<GoodsReceiptNote> findByDuplicateOf_GrnIdOrderByGrnIdAsc(Long grnId);

    <S extends GoodsReceiptNote> S save(S note);
}
