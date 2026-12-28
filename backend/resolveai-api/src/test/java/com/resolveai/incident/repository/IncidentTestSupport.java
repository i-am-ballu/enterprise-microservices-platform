package com.resolveai.incident.repository;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import com.resolveai.incident.entity.BusinessCase;
import com.resolveai.incident.entity.DeliveryIncident;
import com.resolveai.procurement.entity.Product;
import com.resolveai.procurement.entity.PurchaseOrder;
import com.resolveai.procurement.entity.PurchaseOrderLine;
import com.resolveai.procurement.entity.Supplier;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

import static com.resolveai.incident.entity.DeliveryIncidentType.PARTIAL_DELIVERY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
@Transactional
abstract class IncidentTestSupport {
    @Autowired
    BusinessCaseRepository cases;

    @Autowired
    DeliveryIncidentRepository incidents;

    @Autowired
    JdbcTemplate jdbc;

    @PersistenceContext
    EntityManager em;

    final String code = "IT-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
    final LocalDate date = LocalDate.of(2026, 1, 15);
    final Supplier supplier = new Supplier(code, "Supplier", true, true);
    final Product product = new Product(code, "Part", "KG", true, true);
    Long creatorId;
    PurchaseOrder order;
    PurchaseOrderLine line;
    Long orderId;
    Long lineId;

    @BeforeEach
    void prepareParents() {
        jdbc.update("""
                INSERT INTO app_user (username, password_hash, display_name, active)
                VALUES (?, ?, 'Case fixture', 1)
                """, code, UUID.randomUUID().toString());
        creatorId = jdbc.queryForObject("SELECT user_id FROM app_user WHERE username = ?", Long.class, code);
        em.persist(supplier);
        em.persist(product);
        order = new PurchaseOrder(code, supplier, creatorId, date, true);
        em.persist(order);
        line = new PurchaseOrderLine(order, 1, product, new BigDecimal("1000"));
        em.persist(line);
        em.flush();
        orderId = order.getPurchaseOrderId();
        lineId = line.getPoLineId();
    }

    BusinessCase saveCase() {
        return cases.save(new BusinessCase(code, "Delivery review", creatorId));
    }

    DeliveryIncident saveIncident(BusinessCase parent, Long scope) {
        return incidents.save(new DeliveryIncident(parent, orderId, scope, PARTIAL_DELIVERY));
    }

    void reload() {
        em.flush();
        em.clear();
    }

    void verifyTime(String query, Long id, LocalDateTime original, LocalDateTime reloaded) {
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        String raw = jdbc.queryForObject(query, String.class, id);
        assertThat(raw).matches(".*\\.[0-9]{3}");
        assertThat(original).isEqualTo(LocalDateTime.parse(raw.replace(' ', 'T')));
        assertThat(reloaded).isEqualTo(original);
    }

    private static SQLException sqlFailure(Runnable insert) {
        var failure = catchThrowableOfType(DataAccessException.class, insert::run);
        assertThat(failure).isNotNull();
        assertThat(failure.getMostSpecificCause()).isInstanceOf(SQLException.class);
        return (SQLException) failure.getMostSpecificCause();
    }

    static void rejects(int code, String constraint, Runnable insert) {
        var sql = sqlFailure(insert);
        assertThat(sql.getErrorCode()).isEqualTo(code);
        assertThat(sql.getMessage()).containsPattern("\\b" + constraint + "\\b");
    }

    static void rejectsReference(long id, String fk, String check, Runnable insert) {
        var sql = sqlFailure(insert);
        if (id == 0 && sql.getErrorCode() == 3819) {
            assertThat(sql.getMessage()).containsPattern("\\b" + check + "\\b");
        } else {
            assertThat(sql.getErrorCode()).isEqualTo(1452);
            assertThat(sql.getMessage()).containsPattern("\\b" + fk + "\\b");
        }
    }

    @AfterTransaction
    void verifyRollback() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery_incident WHERE purchase_order_id = ?",
                Integer.class, orderId)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM business_case WHERE created_by_user_id = ?",
                Integer.class, creatorId)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE username = ?", Integer.class, code)).isZero();
    }
}
