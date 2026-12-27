package com.resolveai.procurement.repository;

import com.resolveai.procurement.entity.Product;
import com.resolveai.procurement.entity.PurchaseOrder;
import com.resolveai.procurement.entity.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.UUID;

abstract class PurchaseOrderTestSupport extends ProcurementTestSupport {

    @Autowired
    PurchaseOrderRepository orders;

    final LocalDate date = LocalDate.of(2026, 1, 15);
    final Supplier supplier = new Supplier(code, "Fixture supplier", true, true);
    final Product product = new Product(code, "Original part", "KG", true, true);
    Long creatorId;

    @BeforeEach
    void prepareReferences() {
        // Transaction-local FK target only. No usable credential or role assignment.
        jdbc.update("""
                INSERT INTO app_user (username, password_hash, display_name, active)
                VALUES (?, ?, 'Order fixture', 1)
                """, code, UUID.randomUUID().toString());
        creatorId = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username = ?", Long.class, code);
        em.persist(supplier);
        em.persist(product);
        em.flush();
    }

    PurchaseOrder saveOrder(String number) {
        return orders.save(new PurchaseOrder(number, supplier, creatorId, date, true));
    }
}
