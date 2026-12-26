package com.resolveai.identity.provisioning;

import com.resolveai.identity.entity.AppUser;
import com.resolveai.identity.entity.Role;
import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.entity.UserRole;
import com.resolveai.identity.repository.AppUserRepository;
import com.resolveai.identity.repository.RoleRepository;
import com.resolveai.identity.repository.UserRoleRepository;
import com.resolveai.identity.service.PasswordService;
import jakarta.persistence.EntityManager;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;

import static com.resolveai.identity.provisioning.ProvisioningFailure.*;

// Registered only by the gated command configuration or an explicit test import.
class DemoUserProvisioningService {
    private enum Account {
        PROCUREMENT("demo.procurement", "Procurement Executive", RoleCode.PROCUREMENT_EXECUTIVE),
        WAREHOUSE("demo.warehouse", "Warehouse Manager", RoleCode.WAREHOUSE_MANAGER),
        FINANCE("demo.finance", "Finance Executive", RoleCode.AUTHORIZED_FINANCE_USER);

        final String username;
        final String displayName;
        final RoleCode code;

        Account(String username, String displayName, RoleCode code) {
            this.username = username;
            this.displayName = displayName;
            this.code = code;
        }
    }

    record Summary(int created, int skipped) {}

    private final AppUserRepository users;
    private final RoleRepository roles;
    private final UserRoleRepository assignments;
    private final PasswordService passwords;
    private final EntityManager em;

    DemoUserProvisioningService(AppUserRepository users, RoleRepository roles,
            UserRoleRepository assignments, PasswordService passwords, EntityManager em) {
        this.users = users;
        this.roles = roles;
        this.assignments = assignments;
        this.passwords = passwords;
        this.em = em;
    }

    @Transactional
    public Summary provision(Function<String, String> environment) {
        var inputs = new EnumMap<Account, String>(Account.class);
        for (Account account : Account.values()) {
            String raw = environment.apply("DEMO_" + account.name() + "_PASSWORD");
            if (raw == null || raw.isEmpty()) {
                throw MISSING_DEMO_PASSWORD.invalidInput();
            }
            try {
                passwords.validateNewPassword(raw);
            } catch (IllegalArgumentException invalid) {
                throw INVALID_PASSWORD_POLICY.invalidInput();
            }
            inputs.put(account, raw);
        }
        if (new HashSet<>(inputs.values()).size() != inputs.size()) {
            throw DUPLICATE_DEMO_PASSWORD.invalidInput();
        }

        var pending = new EnumMap<Account, Role>(Account.class);
        for (Account account : Account.values()) {
            Role role = roles.findByRoleCode(account.code)
                    .orElseThrow(MISSING_BUSINESS_ROLE::failure);
            var existing = users.findByUsername(account.username);
            if (existing.isPresent()) {
                verifyExisting(existing.get(), account, inputs.get(account));
            } else {
                pending.put(account, role);
            }
        }

        pending.forEach((account, role) -> {
            String hash;
            try {
                hash = passwords.encode(inputs.get(account));
            } catch (RuntimeException error) {
                throw PASSWORD_ENCODING_FAILED.failure();
            }
            var user = users.save(new AppUser(account.username, hash,
                    account.displayName, true));
            assignments.save(new UserRole(user, role, null));
        });
        em.flush();
        return new Summary(pending.size(), inputs.size() - pending.size());
    }

    private void verifyExisting(AppUser user, Account expected, String raw) {
        // MySQL's username collation can match a differently spelled account.
        if (!user.isActive() || !expected.username.equals(user.getUsername())
                || !expected.displayName.equals(user.getDisplayName())
                || !assignments.findRoleCodesByUserId(user.getUserId()).equals(List.of(expected.code))
                || !passwords.matches(raw, storedHash(user))) {
            throw ACCOUNT_CONSISTENCY_MISMATCH.failure();
        }
    }

    private String storedHash(AppUser user) {
        return em.createQuery("select u.passwordHash from AppUser u where u.userId = :id", String.class)
                .setParameter("id", user.getUserId()).getSingleResult();
    }
}
