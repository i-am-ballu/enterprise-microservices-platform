package com.resolveai.identity.repository;

import com.resolveai.identity.entity.UserRole;
import com.resolveai.identity.entity.UserRoleId;
import org.hibernate.Hibernate;
import org.hibernate.Session;
import org.hibernate.SessionEventListener;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

import static com.resolveai.identity.entity.RoleCode.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserRoleRepositoryIntegrationTest extends IamRepositoryTestSupport {

    @Autowired
    UserRoleRepository assignments;

    @Test
    void persistsCompositeKeyAndNullableBootstrapAssigner() {
        var user = newUser(true);
        em.persist(user);
        var role = role(WAREHOUSE_MANAGER);
        var key = new UserRoleId(user.getUserId(), role.getRoleId());
        assertThat(assignments.existsById(key)).isFalse();

        var saved = assignments.save(new UserRole(user, role, null));
        flushAndClear();

        assertThat(assignments.existsById(key)).isTrue();
        var loaded = em.find(UserRole.class, key);
        assertThat(loaded.getId()).isEqualTo(key);
        assertThat(loaded.getUser().getUserId()).isEqualTo(key.getUserId());
        assertThat(loaded.getRole().getRoleId()).isEqualTo(key.getRoleId());
        assertThat(loaded.getAssignedAt()).isNotNull().isEqualTo(saved.getAssignedAt());
        assertStoredTimestamp(loaded.getAssignedAt(), """
                SELECT CAST(assigned_at AS CHAR) FROM user_role
                WHERE user_id = ? AND role_id = ?
                """, key.getUserId(), key.getRoleId());
        assertThat(loaded.getAssignedBy()).isNull();
    }

    @Test
    void fetchesOnlyThisUsersAssignmentsAndRolesInOneStatement() {
        var user = newUser(true);
        var assigner = newUser(true);
        em.persist(user);
        em.persist(assigner);
        assignments.save(new UserRole(user, role(PROCUREMENT_EXECUTIVE), assigner));
        assignments.save(new UserRole(user, role(WAREHOUSE_MANAGER), assigner));
        assignments.save(new UserRole(assigner, role(AUTHORIZED_FINANCE_USER), null));
        flushAndClear();

        var counter = new StatementCounter();
        em.unwrap(Session.class).addEventListeners(counter);
        var rows = assignments.findAllById_UserId(user.getUserId());
        assertThat(rows).hasSize(2).allSatisfy(row -> {
            assertThat(row.getId().getUserId()).isEqualTo(user.getUserId());
            assertThat(Hibernate.isInitialized(row.getRole())).isTrue();
        });
        assertThat(rows).extracting(row -> row.getRole().getRoleCode())
                .containsExactlyInAnyOrder(PROCUREMENT_EXECUTIVE, WAREHOUSE_MANAGER);
        assertThat(counter.executions).isEqualTo(1);

        // The assigner is intentionally lazy and outside the role query count.
        assertThat(rows).allSatisfy(row ->
                assertThat(row.getAssignedBy().getUsername()).isEqualTo(assigner.getUsername()));
    }

    @Test
    void projectsOnlyTheRequestedUsersRoleCodesInOneStatement() {
        var user = newUser(true);
        var other = newUser(true);
        em.persist(user);
        em.persist(other);
        assignments.save(new UserRole(user, role(PROCUREMENT_EXECUTIVE), null));
        assignments.save(new UserRole(user, role(WAREHOUSE_MANAGER), null));
        assignments.save(new UserRole(other, role(AUTHORIZED_FINANCE_USER), null));
        flushAndClear();

        var counter = new StatementCounter();
        em.unwrap(Session.class).addEventListeners(counter);
        assertThat(assignments.findRoleCodesByUserId(user.getUserId()))
                .containsExactlyInAnyOrder(PROCUREMENT_EXECUTIVE, WAREHOUSE_MANAGER);
        assertThat(counter.executions).isEqualTo(1);
    }

    @Test
    void mysqlRejectsDuplicateAssignment() {
        var user = newUser(true);
        em.persist(user);
        var role = role(WAREHOUSE_MANAGER);
        assignments.save(new UserRole(user, role, null));
        flushAndClear();

        // save() may merge an existing composite ID. Force a second INSERT on the same transaction.
        assertThatThrownBy(() -> jdbc.update("insert into user_role (user_id, role_id) values (?, ?)",
                user.getUserId(), role.getRoleId())).isInstanceOf(DuplicateKeyException.class);
    }

    private static final class StatementCounter implements SessionEventListener {
        private int executions;

        @Override
        public void jdbcExecuteStatementStart() {
            executions++;
        }
    }
}
