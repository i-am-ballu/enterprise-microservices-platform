package com.resolveai.procurement.repository;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = {TestDatabaseGuard.class, TestJwtKey.class})
@Transactional
abstract class ProcurementTestSupport {

    @PersistenceContext
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    final String code = "IT-" + UUID.randomUUID().toString().toUpperCase(java.util.Locale.ROOT);

    void reload() {
        em.flush();
        em.clear();
    }

    // Compare the server's literal DATETIME fields independently of JDBC temporal conversions.
    void assertStoredTimes(String table, Long id, LocalDateTime created, LocalDateTime updated) {
        String sql = switch (table) {
            case "supplier" -> "SELECT CAST(created_at AS CHAR), CAST(updated_at AS CHAR) FROM supplier WHERE supplier_id = ?";
            case "product" -> "SELECT CAST(created_at AS CHAR), CAST(updated_at AS CHAR) FROM product WHERE product_id = ?";
            default -> throw new IllegalArgumentException("Unknown master table");
        };
        jdbc.queryForObject(sql, (rs, row) -> {
            assertThat(created).as("stored created_at").isEqualTo(LocalDateTime.parse(rs.getString(1).replace(' ', 'T')));
            assertThat(updated).as("stored updated_at").isEqualTo(LocalDateTime.parse(rs.getString(2).replace(' ', 'T')));
            return true;
        }, id);
    }

    void verifyTimestamps(String table, LocalDateTime created, LocalDateTime updated) {
        assertThat(jdbc.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = ?
                  AND column_name IN ('created_at', 'updated_at')
                  AND data_type = 'datetime' AND datetime_precision = 3
                """, Integer.class, table)).isEqualTo(2);
        assertThat(created).isNotNull().isEqualTo(updated);
        assertThat(created.getNano() % 1_000_000).isZero();
    }
}
