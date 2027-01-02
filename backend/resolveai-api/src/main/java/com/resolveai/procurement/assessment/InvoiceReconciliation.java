package com.resolveai.procurement.assessment;

import com.resolveai.procurement.impact.ImpactSourceReader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.math.BigDecimal;
import java.util.List;

/** Only a single, independently attributable invoice line is supported in this MVP. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class InvoiceReconciliation {
    private final ProcurementDiscrepancySource receipts;
    private final ImpactSourceReader sources;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public InvoiceReconciliation(ProcurementDiscrepancySource receipts, ImpactSourceReader sources,
                                 JdbcTemplate jdbc) {
        this.receipts = receipts;
        this.sources = sources;
        this.jdbc = jdbc;
        this.clock = Clock.systemUTC();
    }

    public enum Match { MATCHED, MISMATCH, UNKNOWN, REVIEW_REQUIRED }
    public record Basis(String orderId, String lineId, String productId, String unit, boolean simulated,
                        String invoiceId, String invoiceLineId, String ordered, String received,
                        String invoiced, Match match, List<String> receiptLines, List<String> reviews,
                        List<String> reasons, Financial financial) {}

    public record Financial(String supplierId, String number, String date, String reference,
                            String currency, String total, String price, String amount, boolean uniqueNumber) {
        public boolean valid(String quantity) {
            if (!uniqueNumber || number.isBlank() || reference.isBlank() || currency == null
                    || !currency.matches("[A-Z]{3}") || total == null || price == null || amount == null) return false;
            try {
                if (java.util.Currency.getInstance(currency).getDefaultFractionDigits() < 0) return false;
                var sum = new BigDecimal(total);
                return sum.signum() > 0 && sum.compareTo(new BigDecimal(amount)) == 0
                        && sum.compareTo(new BigDecimal(price).multiply(new BigDecimal(quantity))) == 0;
            } catch (IllegalArgumentException invalid) {
                return false;
            }
        }
    }

    private Financial financial(long invoice, long invoiceLine) {
        return jdbc.queryForObject("""
                SELECT h.supplier_id,h.supplier_invoice_number,h.invoice_date,h.source_reference,h.currency_code,
                       h.invoice_amount,l.unit_price,l.line_amount,
                       (SELECT COUNT(*) FROM procurement_invoice x WHERE x.supplier_id=h.supplier_id
                          AND x.supplier_invoice_number=h.supplier_invoice_number)
                FROM procurement_invoice h JOIN procurement_invoice_line l USING (procurement_invoice_id)
                WHERE h.procurement_invoice_id=? AND l.procurement_invoice_line_id=?
                """, (r,i) -> new Financial(r.getString(1),r.getString(2),r.getString(3),r.getString(4),
                r.getString(5),r.getString(6),r.getString(7),r.getString(8),r.getLong(9)==1), invoice, invoiceLine);
    }

    public void lock(long order) {
        // Lock the supplier-number range, including equivalent invoices on other orders.
        jdbc.queryForList("""
                SELECT x.procurement_invoice_id FROM procurement_invoice h
                JOIN procurement_invoice x FORCE INDEX (idx_proc_invoice_supplier_number)
                  ON x.supplier_id=h.supplier_id AND x.supplier_invoice_number=h.supplier_invoice_number
                WHERE h.purchase_order_id=? FOR SHARE
                """, Long.class, order);
        jdbc.queryForList("""
                SELECT procurement_invoice_id FROM procurement_invoice FORCE INDEX (idx_proc_invoice_order_supplier)
                WHERE purchase_order_id=? FOR SHARE
                """, Long.class, order).forEach(id -> jdbc.queryForList("""
                SELECT procurement_invoice_line_id FROM procurement_invoice_line FORCE INDEX (idx_proc_invoice_line_header)
                WHERE procurement_invoice_id=? FOR SHARE
                """, Long.class, id));
    }

    public Basis read(long order, long lineId) {
        var snapshot = receipts.read(order);
        var line = snapshot.lines().stream().filter(l -> l.lineId() == lineId).findFirst().orElseThrow();
        var facts = sources.read(order, line, snapshot.simulated(), clock.instant());
        if (facts.invoices().size() != 1 || !facts.issues().isEmpty()) throw new UnsupportedInvoice();
        var bill = facts.invoices().getFirst();
        if (jdbc.queryForObject("""
                SELECT COUNT(*) FROM procurement_invoice_line WHERE procurement_invoice_id=? OR po_line_id=?
                """, Long.class, bill.id(), lineId) != 1) throw new UnsupportedInvoice();
        Match match = switch (snapshot.reliability()) {
            case REVIEW_REQUIRED -> Match.REVIEW_REQUIRED;
            case INSUFFICIENT_EVIDENCE -> Match.UNKNOWN;
            case DETERMINATE -> line.received().map(q -> q.compareTo(line.ordered()) == 0
                    && q.compareTo(bill.quantity()) == 0 ? Match.MATCHED : Match.MISMATCH).orElse(Match.UNKNOWN);
        };
        return new Basis(Long.toString(order), Long.toString(lineId), Long.toString(line.productId()), line.unit(),
                snapshot.simulated(), Long.toString(bill.id()), Long.toString(bill.invoiceLine()),
                line.ordered().toPlainString(), line.received().map(q -> q.toPlainString()).orElse(null),
                bill.quantity().toPlainString(), match, line.contributors().stream().map(String::valueOf).toList(),
                snapshot.documents().stream().filter(d -> d.receiptLines().stream().anyMatch(line.contributors()::contains))
                        .flatMap(d -> d.reviews().stream()).sorted().map(String::valueOf).toList(), snapshot.reasons(),
                financial(bill.id(),bill.invoiceLine()));
    }

    public static final class UnsupportedInvoice extends RuntimeException {}
}
