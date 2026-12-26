package com.resolveai.identity.service;

import com.resolveai.identity.entity.UserRole;
import com.resolveai.identity.repository.IamRepositoryTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static com.resolveai.identity.entity.RoleCode.*;
import static org.assertj.core.api.Assertions.*;

class IdentityServiceIntegrationTest extends IamRepositoryTestSupport {

    @Autowired
    IdentityService service;

    @Test
    void allLookupPathsAgreeForMultipleAssignments() {
        var user = newUser(true);
        em.persist(user);
        em.persist(new UserRole(user, role(PROCUREMENT_EXECUTIVE), null));
        em.persist(new UserRole(user, role(WAREHOUSE_MANAGER), null));
        flushAndClear();

        var profile = service.getUserById(user.getUserId());
        assertThat(profile.username()).isEqualTo(user.getUsername());
        assertThat(profile.roles()).containsExactlyInAnyOrder(PROCUREMENT_EXECUTIVE, WAREHOUSE_MANAGER);
        assertThat(service.getUserByUsername(user.getUsername())).isEqualTo(profile);
        assertThat(service.getActiveUserByUsername(user.getUsername())).isEqualTo(profile);
        assertThat(service.getRoleCodes(user.getUserId())).isEqualTo(profile.roles());
    }

    @Test
    void inactiveAccountRetainsItsAssignmentButHasNoEffectiveRoles() {
        var user = newUser(false);
        em.persist(user);
        em.persist(new UserRole(user, role(AUTHORIZED_FINANCE_USER), null));
        flushAndClear();

        var profile = service.getUserByUsername(user.getUsername());
        assertThat(profile.active()).isFalse();
        assertThat(profile.roles()).isEmpty();
        assertThat(service.getRoleCodes(user.getUserId())).isEmpty();
        assertThatThrownBy(() -> service.getActiveUserByUsername(user.getUsername()))
                .isInstanceOf(ActiveUserUnavailableException.class).hasMessage("Account unavailable");
    }

    @Test
    void activeAccountWithoutAssignmentsHasNoEffectiveRoles() {
        var user = newUser(true);
        em.persist(user);
        flushAndClear();

        assertThat(service.getActiveUserByUsername(user.getUsername()).roles()).isEmpty();
    }

    @Test
    void missingAccountUsesLookupSpecificErrors() {
        String name = newUser(true).getUsername();
        assertThatThrownBy(() -> service.getUserByUsername(name)).isInstanceOf(UserNotFoundException.class);
        assertThatThrownBy(() -> service.getActiveUserByUsername(name))
                .isInstanceOf(ActiveUserUnavailableException.class).hasMessage("Account unavailable");
    }
}
