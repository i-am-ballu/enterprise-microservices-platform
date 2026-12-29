package com.resolveai.evidence;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

import static com.resolveai.incident.entity.DeliveryIncidentType.PARTIAL_DELIVERY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
@Transactional
abstract class EvidenceTestSupport {
    @Autowired EvidenceReferenceRepository refs;
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager em;

    final String code = "IT-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
    final LocalDate date = LocalDate.of(2026, 1, 15);
    final Supplier supplier = new Supplier(code, "Supplier", true, true);
    final Product product = new Product(code, "Part", "KG", true, true);
    Long creatorId;
    PurchaseOrder order;
    PurchaseOrderLine line;
    Long incident;
    BusinessCase parent;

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

        parent = new BusinessCase(code, "Evidence", creatorId);
        em.persist(parent);
        incident = createIncident(line.getPoLineId());
    }

    Long createIncident(Long scope) {
        var target = new DeliveryIncident(parent, order.getPurchaseOrderId(), scope, PARTIAL_DELIVERY);
        em.persist(target);
        em.flush();
        return target.getDeliveryIncidentId();
    }

    EvidenceReference observation(Long target) {
        return new EvidenceReference(target, EvidenceSourceType.PURCHASE_ORDER_LINE,
                line.getPoLineId().toString(), EvidenceRole.ORDERED_QUANTITY, code, true, EvidenceValidityState.VALID);
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    static void rejects(int code, String name, Runnable operation) {
        Throwable failure = catchThrowable(operation::run);
        assertThat(failure).isNotNull();
        while (!(failure instanceof SQLException) && failure.getCause() != null) {
            failure = failure.getCause();
        }
        assertThat(failure).isInstanceOf(SQLException.class);
        SQLException sql = (SQLException) failure;
        assertThat(sql.getErrorCode()).isEqualTo(code);
        assertThat(sql.getMessage()).containsPattern("\\b" + name + "\\b");
        if (code == 1451 || code == 1452) {
            assertThat(sql.getSQLState()).isEqualTo("23000");
        } else {
            assertThat(sql.getSQLState()).isEqualTo("HY000");
        }
    }

    @AfterTransaction
    void verifyRollback() {
        assertThat(count("SELECT COUNT(*) FROM evidence_reference WHERE delivery_incident_id=?", incident)).isZero();
        assertThat(count("SELECT COUNT(*) FROM business_case WHERE case_number=?", code)).isZero();
        assertThat(count("SELECT COUNT(*) FROM app_user WHERE username=?", code)).isZero();
    }
}
