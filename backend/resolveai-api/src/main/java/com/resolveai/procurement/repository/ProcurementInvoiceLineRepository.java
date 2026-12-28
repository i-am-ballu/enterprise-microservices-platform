package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.ProcurementInvoiceLine;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface ProcurementInvoiceLineRepository extends Repository<ProcurementInvoiceLine, Long> {

    Optional<ProcurementInvoiceLine> findById(Long invoiceLineId);

    List<ProcurementInvoiceLine> findByProcurementInvoice_ProcurementInvoiceIdOrderByProcurementInvoiceLineIdAsc(
            Long invoiceId);

    List<ProcurementInvoiceLine> findByPurchaseOrderLine_PoLineIdOrderByProcurementInvoiceLineIdAsc(Long poLineId);

    <S extends ProcurementInvoiceLine> S save(S line);
}
