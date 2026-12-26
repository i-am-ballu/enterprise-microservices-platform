package com.resolveai.identity.auth;

import com.resolveai.TestJwtKey;
import com.resolveai.identity.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.convert.ConversionService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.resolveai.identity.entity.RoleCode.*;
import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig
@ContextConfiguration(classes = AuthApiTest.Web.class, initializers = TestJwtKey.class)
class AuthApiTest {
    @TestConfiguration
    @EnableWebMvc
    @EnableWebSecurity
    @PropertySource("classpath:application.properties")
    @Import({ApiSecurity.class, JwtConfiguration.class, AuthController.class})
    static class Web {
        @Bean static ConversionService conversionService() {
            return new ApplicationConversionService();
        }
    }

    @MockitoBean CredentialService credentials;
    @MockitoBean IdentityService identities;
    @Autowired AccessTokens tokens;
    @Autowired JwtDecoder decoder;
    @Autowired ApiSecurity security;
    private MockMvc mvc;
    private final UserInfo user = new UserInfo(41L, "alex", "Alex", true, Set.of(WAREHOUSE_MANAGER));
    private final JsonMapper mapper = new JsonMapper();

    @BeforeEach
    void setup(@Autowired WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void loginThenMeUsesCurrentRolesAndRejectsDeactivation() throws Exception {
        String input = UUID.randomUUID().toString();
        when(credentials.authenticate("alex", input)).thenReturn(user);
        var request = mapper.writeValueAsString(Map.of("username", "alex", "password", input));
        String json = mvc.perform(post("/api/auth/login").contentType("application/json").content(request))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.tokenType").value("Bearer")).andExpect(jsonPath("$.expiresIn").value(1800))
                .andExpect(jsonPath("$.user.roles[0]").value("WAREHOUSE_MANAGER"))
                .andReturn().getResponse().getContentAsString();
        assertThat(json.contains(input) || json.contains("password")).isFalse();
        String token = mapper.readTree(json).path("accessToken").asString();
        var verified = decoder.decode(token);
        assertThat(verified.getSubject()).isEqualTo("41");
        assertThat(verified.getClaims().keySet()).containsOnly("iss", "aud", "sub", "iat", "exp", "jti");
        assertThat(verified.getHeaders().get("alg")).isEqualTo("HS256");

        var changed = new UserInfo(41L, "alex", "Alex", true, Set.of(PROCUREMENT_EXECUTIVE));
        when(identities.getUserById(41L)).thenReturn(changed);
        var authentication = security.currentAccount(verified);
        assertThat(authentication.getAuthorities()).extracting("authority").containsExactly("ROLE_PROCUREMENT_EXECUTIVE");
        assertThat(authentication.getCredentials()).isNull();
        String me = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.roles[0]").value("PROCUREMENT_EXECUTIVE"))
                .andReturn().getResponse().getContentAsString();
        assertThat(me).doesNotContain("password", "accessToken");
        when(identities.getUserById(41L)).thenReturn(new UserInfo(41L, "alex", "Alex", false, Set.of()));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsInvalidAndMissingTokensAndIgnoresQueryTokens() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").param("access_token", tokens.issue(41)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer broken"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
        verifyNoInteractions(identities);
    }

    @Test
    void deniesUnspecifiedRoutesEvenToAuthenticatedUsers() throws Exception {
        when(identities.getUserById(41L)).thenReturn(user);
        mvc.perform(get("/api/other").header("Authorization", "Bearer " + tokens.issue(41)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    @Test
    void loginFailuresAreGenericAndLimitedBeforeCredentialVerification() throws Exception {
        when(credentials.authenticate(any(), any())).thenThrow(new BadCredentialsException("private"));
        for (int i = 0; i < 11; i++) {
            var result = mvc.perform(post("/api/auth/login").with(request -> {
                request.setRemoteAddr("192.0.2.10");
                return request;
            }).contentType("application/json").content("{}"));
            if (i < 10) {
                result.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("INVALID_CREDENTIALS"));
            } else {
                result.andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
            }
        }
        verify(credentials, times(10)).authenticate(null, null);
    }

    @Test
    void corsAllowsOnlyConfiguredOrigins() throws Exception {
        for (String origin : Set.of("http://localhost:4200", "https://untrusted.example")) {
            var result = mvc.perform(options("/api/auth/me").header("Origin", origin)
                    .header("Access-Control-Request-Method", "GET")
                    .header("Access-Control-Request-Headers", "Authorization"));
            if (origin.startsWith("http://localhost")) {
                result.andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin));
            } else {
                result.andExpect(status().isForbidden()).andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
            }
        }
    }
}
