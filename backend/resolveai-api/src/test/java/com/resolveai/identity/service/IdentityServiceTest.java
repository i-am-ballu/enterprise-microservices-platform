package com.resolveai.identity.service;

import com.resolveai.identity.entity.AppUser;
import com.resolveai.identity.repository.AppUserRepository;
import com.resolveai.identity.repository.UserRoleRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.resolveai.identity.entity.RoleCode.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class IdentityServiceTest {
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final UserRoleRepository assignments = mock(UserRoleRepository.class);
    private final IdentityService service = new DefaultIdentityService(users, assignments);
    private final String marker = UUID.randomUUID().toString();

    private AppUser account(boolean active) {
        var user = new AppUser("alex", marker, "Alex", active);
        ReflectionTestUtils.setField(user, "userId", 42L);
        return user;
    }

    @Test
    void returnsImmutableProfileWithoutHash() {
        when(users.findById(42L)).thenReturn(Optional.of(account(true)));
        when(assignments.findRoleCodesByUserId(42L)).thenReturn(List.of(PROCUREMENT_EXECUTIVE, WAREHOUSE_MANAGER));

        var info = service.getUserById(42L);
        assertThat(info.userId()).isEqualTo(42L);
        assertThat(info.username()).isEqualTo("alex");
        assertThat(info.displayName()).isEqualTo("Alex");
        assertThat(info.active()).isTrue();
        assertThat(info.roles()).containsExactlyInAnyOrder(PROCUREMENT_EXECUTIVE, WAREHOUSE_MANAGER);
        assertThatThrownBy(() -> info.roles().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThat(new JsonMapper().writeValueAsString(info)).doesNotContain(marker, "passwordHash", "password_hash");
        assertThat(info.toString()).doesNotContain(marker, "passwordHash");
        verify(assignments).findRoleCodesByUserId(42L);
    }

    @Test
    void activeAccountWithoutAssignmentsHasNoImplicitRole() {
        when(users.findByUsernameAndActiveTrue("alex")).thenReturn(Optional.of(account(true)));
        when(assignments.findRoleCodesByUserId(42L)).thenReturn(List.of());
        var info = service.getActiveUserByUsername("alex");
        assertThat(info.active()).isTrue();
        assertThat(info.roles()).isEmpty();
    }

    @Test
    void returnsAssignedRolesById() {
        when(users.findById(42L)).thenReturn(Optional.of(account(true)));
        when(assignments.findRoleCodesByUserId(42L)).thenReturn(List.of(AUTHORIZED_FINANCE_USER));
        assertThat(service.getRoleCodes(42L)).containsExactly(AUTHORIZED_FINANCE_USER);
    }

    @Test
    void inactiveProfileAndRoleLookupSkipAssignments() {
        var user = account(false);
        when(users.findByUsername("alex")).thenReturn(Optional.of(user));
        when(users.findById(42L)).thenReturn(Optional.of(user));
        var info = service.getUserByUsername("alex");
        assertThat(info.active()).isFalse();
        assertThat(info.roles()).isEmpty();
        assertThat(service.getRoleCodes(42L)).isEmpty();
        verifyNoInteractions(assignments);
    }

    @Test
    void ordinaryLookupsReportMissingUsers() {
        assertThatThrownBy(() -> service.getUserById(42L)).isInstanceOf(UserNotFoundException.class);
        assertThatThrownBy(() -> service.getUserByUsername("alex")).isInstanceOf(UserNotFoundException.class);
        assertThatThrownBy(() -> service.getRoleCodes(42L)).isInstanceOf(UserNotFoundException.class);
        verifyNoInteractions(assignments);
    }

    @Test
    void activeLookupConcealsMissingAndInactiveAccounts() {
        when(users.findByUsernameAndActiveTrue("alex")).thenReturn(Optional.of(account(false)));
        for (String name : List.of("alex", "absent")) {
            assertThatThrownBy(() -> service.getActiveUserByUsername(name))
                    .isInstanceOf(ActiveUserUnavailableException.class).hasMessage("Account unavailable");
        }
        verifyNoInteractions(assignments);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void rejectsInvalidIds(Long id) {
        assertThatIllegalArgumentException().isThrownBy(() -> service.getUserById(id));
        assertThatIllegalArgumentException().isThrownBy(() -> service.getRoleCodes(id));
        verifyNoInteractions(users, assignments);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", " alex", "alex ", "a\nb"})
    void rejectsInvalidNames(String name) {
        assertThatIllegalArgumentException().isThrownBy(() -> service.getUserByUsername(name));
        assertThatIllegalArgumentException().isThrownBy(() -> service.getActiveUserByUsername(name));
        verifyNoInteractions(users, assignments);
    }

    @Test
    void respectsVarcharCharacterLimit() {
        String name = "a".repeat(100);
        assertThatThrownBy(() -> service.getUserByUsername(name)).isInstanceOf(UserNotFoundException.class);
        verify(users).findByUsername(name);
        assertThatIllegalArgumentException().isThrownBy(() -> service.getUserByUsername(name + "a"));
        verifyNoMoreInteractions(users);
    }
}
