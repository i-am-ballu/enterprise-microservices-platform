package com.resolveai.identity.service;

import com.resolveai.identity.entity.RoleCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Current read even after a repeatable-read snapshot. Hold membership through owner commit. */
@Service
public class CurrentRoleGuard {
    private final JdbcTemplate jdbc;

    public CurrentRoleGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireActiveRole(long userId, RoleCode role) {
        if (jdbc.queryForList("""
                SELECT u.user_id FROM app_user u
                JOIN user_role ur ON ur.user_id=u.user_id
                JOIN `role` r ON r.role_id=ur.role_id
                WHERE u.user_id=? AND u.active=1 AND r.role_code=? FOR SHARE
                """, Long.class, userId, role.name()).isEmpty()) {
            throw new AccessDeniedException("Current role required");
        }
    }
}
