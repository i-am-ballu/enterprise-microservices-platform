package com.resolveai.identity.repository;

import com.resolveai.TestDatabaseGuard;
import com.resolveai.TestJwtKey;
import com.resolveai.identity.entity.AppUser;
import com.resolveai.identity.entity.Role;
import com.resolveai.identity.entity.RoleCode;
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
public abstract class IamRepositoryTestSupport {

    @PersistenceContext
    protected EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    protected AppUser newUser(boolean active) {
        String token = UUID.randomUUID().toString();
        return new AppUser("iam-it-" + token, UUID.randomUUID().toString(), "IAM fixture", active);
    }

    // V2 owns the catalog. Missing entries must fail the test.
    protected Role role(RoleCode code) {
        return em.createQuery("select r from Role r where r.roleCode = :code", Role.class)
                .setParameter("code", code).getSingleResult();
    }

    // CAST AS CHAR keeps the independent reference value out of JDBC timestamp conversion.
    void assertStoredTimestamp(LocalDateTime actual, String sql, Object... keys) {
        String raw = jdbc.queryForObject(sql, String.class, keys);
        assertThat(raw).matches(".*[.][0-9]{3}");
        assertThat(actual).isEqualTo(LocalDateTime.parse(raw.replace(' ', 'T')));
        assertThat(actual.getNano() % 1_000_000).isZero();
    }

    protected void flushAndClear() {
        em.flush();
        em.clear();
    }
}
