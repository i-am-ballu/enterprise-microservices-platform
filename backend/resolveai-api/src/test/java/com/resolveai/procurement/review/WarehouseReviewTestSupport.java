package com.resolveai.procurement.review;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
@Transactional
abstract class WarehouseReviewTestSupport {
    @Autowired JdbcTemplate jdbc;
    @Autowired WarehouseReviewRecorder recorder;
    @Autowired WarehouseReceiptReviewRepository reviews;
    @PersistenceContext EntityManager em;
    WarehouseReviewFixtures f;

    @BeforeEach
    void prepare() {
        f = new WarehouseReviewFixtures(jdbc);
        WarehouseReviewFixtures.login(f.actor);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @AfterTransaction
    void rolledBack() {
        assertThat(count("SELECT COUNT(*) FROM warehouse_receipt_review WHERE grn_id=?", f.subject)).isZero();
        assertThat(count("SELECT COUNT(*) FROM audit_event WHERE actor_user_id=?", f.actor)).isZero();
        assertThat(count("SELECT COUNT(*) FROM purchase_order WHERE po_number=?", f.code)).isZero();
    }
}
