package com.resolveai.procurement.assessment;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.TreeMap;

@Service
public class DeliverySourceValidator {
    private final JdbcTemplate jdbc;

    public DeliverySourceValidator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public DeliverySources validate(long order, long line, long claim, java.util.List<Long> contributors) {
        var claims = new HashSet<Long>();
        var contexts = new HashSet<Boolean>();
        jdbc.query("""
                SELECT c.confirmation_id,p.is_simulated FROM purchase_order p
                JOIN purchase_order_line l ON l.purchase_order_id=p.purchase_order_id
                JOIN supplier_confirmation c ON c.purchase_order_id=p.purchase_order_id
                    AND c.supplier_id=p.supplier_id AND c.po_line_id=l.po_line_id
                WHERE p.purchase_order_id=? AND l.po_line_id=? AND c.confirmation_type='DELIVERY_CLAIM'
                    AND c.is_simulated=p.is_simulated
                """, r -> {
            claims.add(r.getLong(1));
            contexts.add(r.getBoolean(2));
        }, order, line);
        if (contexts.size() != 1) throw new IllegalStateException("Unknown claim provenance");
        boolean simulated = contexts.iterator().next();
        var membership = new TreeMap<Long, Long>();
        jdbc.query("""
                SELECT l.grn_line_id,g.grn_id FROM goods_receipt_line l
                JOIN goods_receipt_note g ON g.grn_id=l.grn_id AND g.purchase_order_id=l.purchase_order_id
                JOIN purchase_order p ON p.purchase_order_id=g.purchase_order_id AND p.supplier_id=g.supplier_id
                WHERE l.purchase_order_id=? AND l.po_line_id=? AND g.is_simulated=? AND p.is_simulated=?
                """, r -> {
            membership.put(r.getLong(1), r.getLong(2));
        }, order, line, simulated, simulated);
        return new DeliverySources(order, line, claim, simulated, membership, new HashSet<>(contributors), claims);
    }
}
