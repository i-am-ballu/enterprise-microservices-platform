package com.resolveai.identity.repository;

import com.resolveai.TestDatabaseGuard;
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
@ContextConfiguration(initializers = TestDatabaseGuard.class)
@Transactional
abstract class IamRepositoryTestSupport {

    @PersistenceContext
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    AppUser newUser(boolean active) {
        String token = UUID.randomUUID().toString();
        return new AppUser("iam-it-" + token, UUID.randomUUID().toString(), "IAM fixture", active);
    }

    // Reuse approved catalog entries when present. Only missing rows belong to this transaction.
    Role role(RoleCode code) {
        var existing = em.createQuery("select r from Role r where r.roleCode = :code", Role.class)
                .setParameter("code", code).getSingleResultOrNull();
        if (existing != null) {
            return existing;
        }
        var role = new Role(code, code.name());
        em.persist(role);
        return role;
    }

    void flushAndClear() {
        em.flush();
        em.clear();
    }
}
