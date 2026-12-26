package com.resolveai.identity.service;

import com.resolveai.identity.entity.AppUser;
import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.repository.AppUserRepository;
import com.resolveai.identity.repository.UserRoleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class DefaultIdentityService implements IdentityService {
    private final AppUserRepository users;
    private final UserRoleRepository assignments;

    DefaultIdentityService(AppUserRepository users, UserRoleRepository assignments) {
        this.users = users;
        this.assignments = assignments;
    }

    @Override
    public UserInfo getUserById(Long userId) {
        return snapshot(requireUser(userId));
    }

    @Override
    public UserInfo getUserByUsername(String username) {
        validateUsername(username);
        return snapshot(users.findByUsername(username).orElseThrow(UserNotFoundException::new));
    }

    @Override
    public UserInfo getActiveUserByUsername(String username) {
        validateUsername(username);
        return snapshot(users.findByUsernameAndActiveTrue(username)
                .filter(AppUser::isActive)
                .orElseThrow(ActiveUserUnavailableException::new));
    }

    @Override
    public Set<RoleCode> getRoleCodes(Long userId) {
        return effectiveRoles(requireUser(userId));
    }

    private AppUser requireUser(Long userId) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("User ID must be positive");
        }
        return users.findById(userId).orElseThrow(UserNotFoundException::new);
    }

    private static void validateUsername(String username) {
        if (username == null || username.isBlank() || !username.equals(username.strip())
                || username.codePointCount(0, username.length()) > 100
                || username.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid username");
        }
    }

    private UserInfo snapshot(AppUser user) {
        return new UserInfo(user.getUserId(), user.getUsername(), user.getDisplayName(),
                user.isActive(), effectiveRoles(user));
    }

    private Set<RoleCode> effectiveRoles(AppUser user) {
        return user.isActive() ? Set.copyOf(assignments.findRoleCodesByUserId(user.getUserId())) : Set.of();
    }
}
