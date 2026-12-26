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

import java.util.UUID;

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

    protected void flushAndClear() {
        em.flush();
        em.clear();
    }
}
