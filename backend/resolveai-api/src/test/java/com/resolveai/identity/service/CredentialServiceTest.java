package com.resolveai.identity.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CredentialServiceTest {
    private final EntityManager em = mock(EntityManager.class);
    private final IdentityService identities = mock(IdentityService.class);
    private final PasswordService passwords = new PasswordService(8, 20);
    private final CredentialService credentials = new CredentialService(em, identities, passwords);
    private final String input = UUID.randomUUID().toString();

    @SuppressWarnings("unchecked")
    private void activeHash(String hash) {
        TypedQuery<String> query = mock(TypedQuery.class);
        when(em.createQuery(contains("u.active = true"), eq(String.class))).thenReturn(query);
        when(query.setParameter("username", "alex")).thenReturn(query);
        when(query.getSingleResultOrNull()).thenReturn(hash);
    }

    @Test
    void verifiesCompatibleOlderPasswordAndOnlyReturnsUserInfo() {
        activeHash("{bcrypt}" + new BCryptPasswordEncoder(4).encode(input));
        var user = new UserInfo(7L, "alex", "Alex", true, Set.of());
        when(identities.getActiveUserByUsername("alex")).thenReturn(user);
        assertThat(credentials.authenticate("alex", input)).isEqualTo(user);
    }

    @Test
    void unknownInactiveMalformedAndWrongCredentialsFailIdentically() {
        for (String hash : new String[]{null, "unsupported", passwords.encode(input.substring(0, 16))}) {
            activeHash(hash);
            assertThatThrownBy(() -> credentials.authenticate("alex", input))
                    .isInstanceOf(BadCredentialsException.class).hasMessage("Invalid credentials");
        }
        verifyNoInteractions(identities);
    }

    @Test
    void invalidInputsNeverAuthenticate() {
        activeHash("{bcrypt}" + new BCryptPasswordEncoder(4).encode(input));
        for (String invalid : new String[]{null, " ", "x".repeat(101)}) {
            assertThatThrownBy(() -> credentials.authenticate(invalid, input)).isInstanceOf(BadCredentialsException.class);
            assertThatThrownBy(() -> credentials.authenticate("alex", invalid)).isInstanceOf(BadCredentialsException.class);
        }
        verifyNoInteractions(identities);
    }
}
