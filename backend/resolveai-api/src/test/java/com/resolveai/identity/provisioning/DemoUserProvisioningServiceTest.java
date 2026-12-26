package com.resolveai.identity.provisioning;

import com.resolveai.identity.entity.AppUser;
import com.resolveai.identity.entity.Role;
import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.repository.AppUserRepository;
import com.resolveai.identity.repository.RoleRepository;
import com.resolveai.identity.repository.UserRoleRepository;
import com.resolveai.identity.service.PasswordService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.resolveai.identity.entity.RoleCode.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DemoUserProvisioningServiceTest {
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final UserRoleRepository assignments = mock(UserRoleRepository.class);
    private final DemoUserProvisioningService service = new DemoUserProvisioningService(
            users, roles, assignments, new PasswordService(8, 20), mock(EntityManager.class));
    private final Map<String, String> inputs = credentials();

    static Map<String, String> credentials() {
        var values = new HashMap<String, String>();
        for (String name : List.of("DEMO_PROCUREMENT_PASSWORD", "DEMO_WAREHOUSE_PASSWORD", "DEMO_FINANCE_PASSWORD")) {
            values.put(name, UUID.randomUUID().toString().substring(0, 16));
        }
        return values;
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "short", "xxxxxxxxxxxxxxxxxxxxx"})
    void validatesEveryInputBeforeRepositoryAccess(String invalid) {
        inputs.put("DEMO_FINANCE_PASSWORD", invalid);
        assertThatIllegalArgumentException().isThrownBy(() -> service.provision(inputs::get))
                .withMessage(invalid == null || invalid.isEmpty() ? "MISSING_DEMO_PASSWORD" : "INVALID_PASSWORD_POLICY");
        verifyNoInteractions(users, roles, assignments);
    }

    @Test
    void rejectsPasswordReuse() {
        inputs.put("DEMO_FINANCE_PASSWORD", inputs.get("DEMO_PROCUREMENT_PASSWORD"));
        assertThatIllegalArgumentException().isThrownBy(() -> service.provision(inputs::get))
                .withMessage("DUPLICATE_DEMO_PASSWORD");
        verifyNoInteractions(users, roles, assignments);
    }

    @Test
    void missingLastRoleStopsAllWrites() {
        for (RoleCode code : List.of(PROCUREMENT_EXECUTIVE, WAREHOUSE_MANAGER)) {
            when(roles.findByRoleCode(code)).thenReturn(Optional.of(new Role(code, code.name())));
        }
        assertThatIllegalStateException().isThrownBy(() -> service.provision(inputs::get))
                .withMessage("Demo provisioning failed: MISSING_BUSINESS_ROLE");
        verify(users, never()).save(any());
        verifyNoInteractions(assignments);
    }

    @Test
    void rejectsDifferentDisplayNameOrUsernameSpelling() {
        when(roles.findByRoleCode(PROCUREMENT_EXECUTIVE))
                .thenReturn(Optional.of(new Role(PROCUREMENT_EXECUTIVE, "Procurement")));
        for (AppUser account : List.of(
                new AppUser("demo.procurement", UUID.randomUUID().toString(), "Other", true),
                new AppUser("Demo.Procurement", UUID.randomUUID().toString(), "Procurement Executive", true))) {
            when(users.findByUsername("demo.procurement")).thenReturn(Optional.of(account));
            assertThatIllegalStateException().isThrownBy(() -> service.provision(inputs::get))
                    .withMessage("Demo provisioning failed: ACCOUNT_CONSISTENCY_MISMATCH");
        }
        verify(users, never()).save(any());
        verifyNoInteractions(assignments);
    }
}
