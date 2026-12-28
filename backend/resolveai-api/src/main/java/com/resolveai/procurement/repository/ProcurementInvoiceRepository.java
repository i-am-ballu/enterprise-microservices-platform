package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.ProcurementInvoice;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface ProcurementInvoiceRepository extends Repository<ProcurementInvoice, Long> {

    Optional<ProcurementInvoice> findById(Long invoiceId);

    List<ProcurementInvoice> findByPurchaseOrder_PurchaseOrderIdOrderByRecordedAtAscProcurementInvoiceIdAsc(Long orderId);

    List<ProcurementInvoice> findBySupplier_SupplierIdAndSupplierInvoiceNumberOrderByRecordedAtAscProcurementInvoiceIdAsc(
            Long supplierId, String number);

    List<ProcurementInvoice> findBySupplier_SupplierIdAndSourceReferenceOrderByRecordedAtAscProcurementInvoiceIdAsc(
            Long supplierId, String sourceReference);

    <S extends ProcurementInvoice> S save(S invoice);
}
