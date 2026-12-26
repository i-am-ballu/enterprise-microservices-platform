package com.resolveai.identity.provisioning;

import com.resolveai.identity.entity.AppUser;
import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.entity.UserRole;
import com.resolveai.identity.repository.AppUserRepository;
import com.resolveai.identity.repository.IamRepositoryTestSupport;
import com.resolveai.identity.repository.UserRoleRepository;
import com.resolveai.identity.service.PasswordService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.UUID;

import static com.resolveai.identity.entity.RoleCode.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Import(DemoUserProvisioningService.class)
class DemoUserProvisioningServiceIntegrationTest extends IamRepositoryTestSupport {
    @Autowired DemoUserProvisioningService service;
    @Autowired PasswordService passwords;
    @Autowired UserRoleRepository assignments;
    @MockitoSpyBean AppUserRepository users;

    private final Map<String, String> inputs = DemoUserProvisioningServiceTest.credentials();

    @Test
    void createsExactlyOneBootstrapAssignmentPerAccountAndPreservesHashesOnRerun() {
        assertThat(service.provision(inputs::get)).isEqualTo(new DemoUserProvisioningService.Summary(3, 0));
        flushAndClear();
        var before = hashes();
        assertThat(service.provision(inputs::get)).isEqualTo(new DemoUserProvisioningService.Summary(0, 3));
        flushAndClear();
        assertThat(before.equals(hashes())).isTrue();
    }

    private Map<String, String> hashes() {
        return Map.of(
                "procurement", check("demo.procurement", "Procurement Executive", PROCUREMENT_EXECUTIVE,
                        "DEMO_PROCUREMENT_PASSWORD"),
                "warehouse", check("demo.warehouse", "Warehouse Manager", WAREHOUSE_MANAGER,
                        "DEMO_WAREHOUSE_PASSWORD"),
                "finance", check("demo.finance", "Finance Executive", AUTHORIZED_FINANCE_USER,
                        "DEMO_FINANCE_PASSWORD"));
    }

    private String check(String username, String display, RoleCode code, String variable) {
        AppUser user = users.findByUsername(username).orElseThrow();
        assertThat(user.isActive()).isTrue();
        assertThat(user.getDisplayName()).isEqualTo(display);
        assertThat(assignments.findAllById_UserId(user.getUserId())).singleElement().satisfies(row -> {
            assertThat(row.getRole().getRoleCode()).isEqualTo(code);
            assertThat(row.getAssignedBy()).isNull();
        });
        String hash = em.createQuery("select u.passwordHash from AppUser u where u.userId = :id", String.class)
                .setParameter("id", user.getUserId()).getSingleResult();
        assertThat(passwords.matches(inputs.get(variable), hash)).isTrue();
        return hash;
    }

    private void existingFinance(boolean active, RoleCode code) {
        var user = users.save(new AppUser("demo.finance", passwords.encode(inputs.get("DEMO_FINANCE_PASSWORD")),
                "Finance Executive", active));
        em.persist(new UserRole(user, role(code), null));
        flushAndClear();
    }

    @Test
    void preservesMatchingAccountWhileAddingMissingOnes() {
        existingFinance(true, AUTHORIZED_FINANCE_USER);
        assertThat(service.provision(inputs::get)).isEqualTo(new DemoUserProvisioningService.Summary(2, 1));
        flushAndClear();
        hashes();
    }

    @Test
    void rejectsInactiveAccount() {
        existingFinance(false, AUTHORIZED_FINANCE_USER);
        assertThatIllegalStateException().isThrownBy(() -> service.provision(inputs::get));
    }

    @Test
    void rejectsWrongRole() {
        existingFinance(true, WAREHOUSE_MANAGER);
        assertThatIllegalStateException().isThrownBy(() -> service.provision(inputs::get));
    }

    @Test
    void rejectsChangedPassword() {
        existingFinance(true, AUTHORIZED_FINANCE_USER);
        inputs.put("DEMO_FINANCE_PASSWORD", UUID.randomUUID().toString().substring(0, 16));
        assertThatIllegalStateException().isThrownBy(() -> service.provision(inputs::get));
    }

    @Test
    void conflictOnSecondUserRollsBackFirstUserAndAssignment(@Autowired PlatformTransactionManager manager) {
        doAnswer(invocation -> {
            em.flush();
            var first = users.findByUsername("demo.procurement").orElseThrow();
            assertThat(assignments.findRoleCodesByUserId(first.getUserId())).containsExactly(PROCUREMENT_EXECUTIVE);
            throw new DataIntegrityViolationException("Simulated concurrent username conflict");
        }).when(users).save(argThat((AppUser user) -> user.getUsername().equals("demo.warehouse")));

        assertThatThrownBy(() -> service.provision(inputs::get)).isInstanceOf(DataIntegrityViolationException.class);
        // Check the joined transaction itself before Spring Test performs its routine rollback.
        new TransactionTemplate(manager).executeWithoutResult(status -> assertThat(status.isRollbackOnly()).isTrue());
        TestTransaction.end();
        TestTransaction.start();
        assertThat(users.existsByUsername("demo.procurement")).isFalse();
        assertThat(users.existsByUsername("demo.warehouse")).isFalse();
        assertThat(users.existsByUsername("demo.finance")).isFalse();
    }
}
