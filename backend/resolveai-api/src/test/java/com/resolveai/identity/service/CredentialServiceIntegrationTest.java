package com.resolveai.identity.service;

import com.resolveai.identity.entity.AppUser;
import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.entity.UserRole;
import com.resolveai.identity.repository.IamRepositoryTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import static org.assertj.core.api.Assertions.*;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class CredentialServiceIntegrationTest extends IamRepositoryTestSupport {
    @Autowired CredentialService credentials;
    @Autowired PasswordService passwords;

    @Test
    void loginAndMeReadStoredAccount(@Autowired MockMvc mvc) throws Exception {
        String raw = UUID.randomUUID().toString().substring(0, 18);
        var user = new AppUser(UUID.randomUUID().toString(), passwords.encode(raw), "Demo", true);
        em.persist(user);
        em.persist(new UserRole(user, role(RoleCode.PROCUREMENT_EXECUTIVE), null));
        flushAndClear();
        var mapper = new JsonMapper();
        String request = mapper.writeValueAsString(Map.of("username", user.getUsername(), "password", raw));
        var result = mvc.perform(post("/api/auth/login").contentType("application/json").content(request))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = mapper.readTree(result).path("accessToken").asString();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value(user.getUsername()))
                .andExpect(jsonPath("$.roles[0]").value("PROCUREMENT_EXECUTIVE"));
    }

    @Test
    void verifiesPersistedHashAndExcludesInactiveOrUnknownUsers() {
        String raw = UUID.randomUUID().toString().substring(0, 18);
        String hash = passwords.encode(raw);
        var active = new AppUser(UUID.randomUUID().toString(), hash, "Active", true);
        var inactive = new AppUser(UUID.randomUUID().toString(), hash, "Inactive", false);
        em.persist(active);
        em.persist(inactive);
        em.persist(new UserRole(active, role(RoleCode.WAREHOUSE_MANAGER), null));
        flushAndClear();

        var current = credentials.authenticate(active.getUsername(), raw);
        assertThat(current.roles()).containsExactly(RoleCode.WAREHOUSE_MANAGER);
        assertThatThrownBy(() -> credentials.authenticate(active.getUsername(), raw + "x"))
                .isInstanceOf(BadCredentialsException.class).hasMessage("Invalid credentials");
        assertThatThrownBy(() -> credentials.authenticate(inactive.getUsername(), raw))
                .isInstanceOf(BadCredentialsException.class).hasMessage("Invalid credentials");
        assertThatThrownBy(() -> credentials.authenticate(UUID.randomUUID().toString(), raw))
                .isInstanceOf(BadCredentialsException.class).hasMessage("Invalid credentials");
    }
}
