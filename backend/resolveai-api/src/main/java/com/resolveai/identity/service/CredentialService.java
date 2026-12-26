package com.resolveai.identity.service;

import jakarta.persistence.EntityManager;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class CredentialService {
    private final EntityManager em;
    private final IdentityService identities;
    private final PasswordService passwords;
    private final String timingHash;

    public CredentialService(EntityManager em, IdentityService identities, PasswordService passwords) {
        this.em = em;
        this.identities = identities;
        this.passwords = passwords;
        this.timingHash = passwords.timingHash();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public UserInfo authenticate(String username, String password) {
        try {
            DefaultIdentityService.validateUsername(username);
        } catch (IllegalArgumentException invalid) {
            throw denied();
        }

        String hash = em.createQuery("""
                select u.passwordHash from AppUser u
                where u.username = :username and u.active = true
                """, String.class).setParameter("username", username).getSingleResultOrNull();
        boolean usable = passwords.supportsHash(hash);
        if (!passwords.matches(password, usable ? hash : timingHash) || !usable) {
            throw denied();
        }
        try {
            var user = identities.getActiveUserByUsername(username);
            if (!user.active()) {
                throw denied();
            }
            return user;
        } catch (ActiveUserUnavailableException unavailable) {
            throw denied();
        }
    }

    private static BadCredentialsException denied() {
        return new BadCredentialsException("Invalid credentials");
    }
}
