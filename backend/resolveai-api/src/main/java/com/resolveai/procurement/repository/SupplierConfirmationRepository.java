package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.SupplierConfirmation;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface SupplierConfirmationRepository extends Repository<SupplierConfirmation, Long> {

    Optional<SupplierConfirmation> findById(Long confirmationId);

    // Collation matches are candidates only. The caller must compare the original evidence.
    @Query("""
            select c from SupplierConfirmation c
            where c.supplier.supplierId = ?1 and c.supplierReference = ?2
              and c.documentRevision = ?3 and c.purchaseOrderLine.poLineId = ?4
            """)
    Optional<SupplierConfirmation> findByDocumentIdentity(Long supplierId, String supplierReference,
                                                         int documentRevision, Long poLineId);

    @Query("""
            select count(c) > 0 from SupplierConfirmation c
            where c.supplier.supplierId = ?1 and c.supplierReference = ?2
              and c.documentRevision = ?3 and c.purchaseOrderLine.poLineId = ?4
            """)
    boolean existsByDocumentIdentity(Long supplierId, String supplierReference, int documentRevision, Long poLineId);

    List<SupplierConfirmation> findByPurchaseOrder_PurchaseOrderIdOrderByRecordedAtAscConfirmationIdAsc(Long orderId);

    List<SupplierConfirmation> findByPurchaseOrderLine_PoLineIdOrderByRecordedAtAscConfirmationIdAsc(Long lineId);

    Optional<SupplierConfirmation> findBySupersedes_ConfirmationId(Long confirmationId);

    <S extends SupplierConfirmation> S save(S confirmation);
}
