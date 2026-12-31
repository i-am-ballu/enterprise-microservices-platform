package com.resolveai.procurement.impact;

import com.resolveai.procurement.assessment.ImpactSources;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource;
import com.resolveai.procurement.entity.ProductionRequirement;
import jakarta.persistence.EntityManager;

import com.resolveai.procurement.repository.InventorySnapshotRepository;
import com.resolveai.procurement.repository.ProcurementInvoiceLineRepository;
import com.resolveai.procurement.repository.PurchaseOrderLineRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

import static com.resolveai.procurement.assessment.ImpactSources.*;

@Service
@Transactional(readOnly = true, propagation = Propagation.MANDATORY)
public class ImpactSourceReader {
    private final JdbcTemplate jdbc;
    private final EntityManager em;
    private final PurchaseOrderLineRepository lines;
    private final InventorySnapshotRepository stock;
    private final ProcurementInvoiceLineRepository invoices;

    public ImpactSourceReader(EntityManager em, JdbcTemplate jdbc, PurchaseOrderLineRepository lines,
                              InventorySnapshotRepository stock, ProcurementInvoiceLineRepository invoices) {
        this.em = em;
        this.jdbc = jdbc;
        this.lines = lines;
        this.stock = stock;
        this.invoices = invoices;
    }

    public ImpactSources read(long order, ProcurementDiscrepancySource.Line line, boolean simulated, Instant at) {
        var cutoff = LocalDateTime.ofInstant(at, ZoneOffset.UTC);
        var item = lines.findById(line.lineId()).orElseThrow(() -> new IllegalStateException("Missing PO line"));
        var po = item.getPurchaseOrder();
        var product = item.getProduct();
        if (po.getPurchaseOrderId() != order || product.getProductId() != line.productId()
                || !item.getUnitOfMeasure().equals(line.unit()) || item.getOrderedQuantity().compareTo(line.ordered()) != 0) {
            throw new IllegalStateException("Inconsistent product or line projection");
        }
        var issues = EnumSet.noneOf(Issue.class);
        if (po.isSimulated() != simulated || product.isSimulated() != simulated
                || po.getSupplier().isSimulated() != simulated) issues.add(Issue.INCONSISTENT_CONTEXT);
        if (!product.getUnitOfMeasure().equals(line.unit())) issues.add(Issue.PRODUCT_UNIT_CHANGED);
        var balances = stock.findCandidatesAtOrBefore(line.productId(), simulated, cutoff, cutoff).stream()
                .map(s -> new Balance(s.getInventorySnapshotId(), s.getUsableQuantity(), s.getUnitOfMeasure(),
                        utc(s.getSnapshotAt()), utc(s.getRecordedAt()))).toList();

        // Include competing PO lines for this product, without treating observations as additive demand.
        var demands = em.createQuery("""
                select r from ProductionRequirement r
                join fetch r.purchaseOrderLine l join fetch l.purchaseOrder p
                where l.product.productId = :product and r.recordedAt <= :cutoff
                  and (p.simulated = :context or r.simulated = :context)
                order by r.requiredBy, r.productionRequirementId
                """, ProductionRequirement.class).setParameter("product", line.productId())
                .setParameter("cutoff", cutoff).setParameter("context", simulated).getResultList().stream()
                .map(r -> {
                    var parent = r.getPurchaseOrderLine();
                    if (r.isSimulated() != simulated || parent.getPurchaseOrder().isSimulated() != simulated) {
                        issues.add(Issue.INCONSISTENT_CONTEXT);
                    }
                    return new Demand(r.getProductionRequirementId(), parent.getPoLineId(), r.getRequiredQuantity(),
                            r.getUnitOfMeasure(), utc(r.getRequiredBy()), utc(r.getRecordedAt()));
                }).toList();
        var bills = new ArrayList<Invoice>();
        for (var row : invoices.findByPurchaseOrderLine_PoLineIdOrderByProcurementInvoiceLineIdAsc(line.lineId())) {
            var bill = row.getProcurementInvoice();
            if (bill.getRecordedAt().isAfter(cutoff) || bill.getInvoiceDate().isAfter(cutoff.toLocalDate())) continue;
            if (bill.isSimulated() != simulated || bill.getPurchaseOrder().getPurchaseOrderId() != order
                    || !bill.getSupplier().getSupplierId().equals(po.getSupplier().getSupplierId())) {
                issues.add(Issue.INCONSISTENT_CONTEXT);
                continue;
            }
            bills.add(new Invoice(bill.getProcurementInvoiceId(), row.getProcurementInvoiceLineId(),
                    row.getInvoicedQuantity(), utc(bill.getRecordedAt())));
        }
        // A later receipt invalidates a coverage assumption. Its recording time is not a delivery time.
        var latest = jdbc.queryForObject("""
                SELECT MAX(g.recorded_at) FROM goods_receipt_note g
                JOIN goods_receipt_line r ON r.grn_id=g.grn_id
                JOIN purchase_order_line l ON l.po_line_id=r.po_line_id
                WHERE l.product_id=? AND g.is_simulated=?
                """, LocalDateTime.class, line.productId(), simulated);
        if ((latest != null && latest.isAfter(cutoff)) || jdbc.queryForObject("""
                SELECT COUNT(*) FROM goods_receipt_note g
                LEFT JOIN warehouse_receipt_review r ON r.grn_id=g.grn_id
                WHERE g.purchase_order_id=? AND (g.receipt_date>? OR g.recorded_at>? OR r.reviewed_at>?)
                """, Long.class, order, cutoff.toLocalDate(), cutoff, cutoff) > 0) issues.add(Issue.FUTURE_RECEIPT);
        if (jdbc.queryForObject("""
                SELECT COUNT(*) FROM supplier_confirmation WHERE po_line_id=? AND recorded_at>?
                """, Long.class, line.lineId(), cutoff) > 0) issues.add(Issue.FUTURE_CLAIM);
        return new ImpactSources(order, line.lineId(), line.productId(), line.unit(), simulated, at,
                balances, demands, bills, Optional.ofNullable(latest).map(ImpactSourceReader::utc), List.copyOf(issues));
    }

    private static Instant utc(LocalDateTime time) { return time.toInstant(ZoneOffset.UTC); }
}
