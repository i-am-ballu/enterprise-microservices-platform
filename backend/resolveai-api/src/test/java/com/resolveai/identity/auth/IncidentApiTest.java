package com.resolveai.identity.auth;

import com.resolveai.TestJwtKey;
import com.resolveai.approval.InvoiceReviews;
import com.resolveai.approval.ReviewController;
import com.resolveai.approval.ReviewPolicy;
import com.resolveai.incident.detection.InvoiceReferral;
import org.springframework.test.context.TestPropertySource;
import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.service.IdentityService;
import com.resolveai.identity.service.UserInfo;
import com.resolveai.incident.api.IncidentController;
import com.resolveai.incident.api.IncidentErrors;
import com.resolveai.incident.detection.IncidentQueries;
import com.resolveai.incident.detection.IncidentViews.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.convert.ConversionService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static com.resolveai.identity.entity.RoleCode.*;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitWebConfig
@TestPropertySource(properties = "resolveai.approval.enabled=true")
@ContextConfiguration(classes = IncidentApiTest.Web.class, initializers = TestJwtKey.class)
class IncidentApiTest {
    @TestConfiguration
    @EnableWebMvc
    @EnableWebSecurity
    @PropertySource("classpath:application.properties")
    @Import({ApiSecurity.class, JwtConfiguration.class, IncidentController.class, IncidentErrors.class, ReviewController.class})
    static class Web {
        @Bean static ConversionService conversionService() { return new ApplicationConversionService(); }
    }

    @MockitoBean IdentityService identity;
    @MockitoBean IncidentQueries queries;
    @MockitoBean InvoiceReviews reviews;
    @MockitoBean InvoiceReferral.Requests requests;
    @Autowired AccessTokens tokens;
    private MockMvc mvc;
    private String bearer;
    private static final String ROOT = "/api/incidents";
    private static final List<String> PATHS = List.of("", "/7", "/7/evidence", "/7/discrepancy",
            "/7/impact", "/7/investigation", "/7/audit");

    @BeforeEach
    void setup(@Autowired WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        bearer = "Bearer " + tokens.issue(41);
        account(PROCUREMENT_EXECUTIVE);
    }

    private void account(RoleCode role) {
        when(identity.getUserById(41L)).thenReturn(new UserInfo(41L, "test", "Test", true, Set.of(role)));
    }

    @Test
    void anonymousCannotReadAnyRoute() throws Exception {
        for (String path : PATHS) mvc.perform(get(ROOT + path)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
        verifyNoInteractions(queries);
    }

    @Test
    void invalidBearerIsRejected() throws Exception {
        mvc.perform(get(ROOT).header("Authorization", "Bearer broken")).andExpect(status().isUnauthorized());
        verifyNoInteractions(queries);
    }

    @Test
    void rolesAreReloadedEvenWithPreviouslyIssuedToken() throws Exception {
        for (var role : List.of(WAREHOUSE_MANAGER, AUTHORIZED_FINANCE_USER)) {
            account(role);
            for (String path : PATHS) mvc.perform(get(ROOT + path).header("Authorization", bearer))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("FORBIDDEN"));
        }
        verifyNoInteractions(queries);
    }

    @Test
    void inactiveAccountCannotRead() throws Exception {
        when(identity.getUserById(41L)).thenReturn(new UserInfo(41L, "test", "Test", false, Set.of(PROCUREMENT_EXECUTIVE)));
        mvc.perform(get(ROOT).header("Authorization", bearer)).andExpect(status().isUnauthorized());
        verifyNoInteractions(queries);
    }

    @Test
    void defaultPagePreservesLargeIdsAndDisablesCaching() throws Exception {
        var row = new Summary("9007199254740993", "2", "3", "4", "PARTIAL_DELIVERY", "OPEN",
                "UNASSESSED", Instant.EPOCH, true);
        when(queries.list(0,20)).thenReturn(new Page(0,20,true,List.of(row)));
        mvc.perform(get(ROOT).header("Authorization", bearer)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.items[0].incidentId").value("9007199254740993"))
                .andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    void explicitPageIsPassedThrough() throws Exception {
        when(queries.list(2,100)).thenReturn(new Page(2,100,false,List.of()));
        mvc.perform(get(ROOT+"?page=2&size=100").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        verify(queries).list(2,100);
    }

    @ParameterizedTest
    @ValueSource(strings = {"?page=-1","?size=0","?size=101","?page=10001","?page=1&page=2","?size=",
            "?sort=priority","?creatorId=1","/0","/-3","/01","/9223372036854775808","/abc/audit","/7/impact?actor=1"})
    void malformedOrUnapprovedParametersRejected(String path) throws Exception {
        mvc.perform(get(ROOT + path).header("Authorization", bearer)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"));
        verifyNoInteractions(queries);
    }

    @Test
    void missingOrForeignIdIsOpaque() throws Exception {
        when(queries.detail(7)).thenThrow(new IncidentQueries.NotVisible());
        mvc.perform(get(ROOT+"/7").header("Authorization", bearer)).andExpect(status().isNotFound())
                .andExpect(content().json("{\"error\":\"INCIDENT_NOT_FOUND\"}"));
    }

    @Test
    void transactionalRoleDenialRemainsForbidden() throws Exception {
        when(queries.audit(7)).thenThrow(new AccessDeniedException("private"));
        mvc.perform(get(ROOT+"/7/audit").header("Authorization", bearer)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));
    }

    @Test
    void internalFailuresHaveNoDetails() throws Exception {
        when(queries.impact(7)).thenThrow(new IllegalStateException("private"));
        mvc.perform(get(ROOT+"/7/impact").header("Authorization", bearer)).andExpect(status().isInternalServerError())
                .andExpect(content().string("{\"error\":\"INCIDENT_READ_FAILED\"}"));
    }

    @Test
    void unmappedPathsAndWritesRemainDenied() throws Exception {
        mvc.perform(get(ROOT+"/7/resolve").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(post(ROOT).header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(delete(ROOT+"/7").header("Authorization", bearer)).andExpect(status().isForbidden());
        verifyNoInteractions(queries);
    }

    @Test
    void preflightAllowsOnlyConfiguredOriginsAndReads() throws Exception {
        String local = "http://localhost:4200";
        mvc.perform(options(ROOT+"/7").header("Origin",local).header("Access-Control-Request-Method","GET")
                .header("Access-Control-Request-Headers","Authorization")).andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin",local));
        mvc.perform(options(ROOT).header("Origin",local).header("Access-Control-Request-Method","POST"))
                .andExpect(status().isForbidden());
        mvc.perform(options(ROOT).header("Origin","https://untrusted.example").header("Access-Control-Request-Method","GET"))
                .andExpect(status().isForbidden());
    }

    @Test void financeQueueRestrictsRolesAndHidesForeignAssignments() throws Exception {
        String path = "/api/invoice-reviews";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization",bearer)).andExpect(status().isForbidden());
        account(WAREHOUSE_MANAGER);
        mvc.perform(get(path).header("Authorization",bearer)).andExpect(status().isForbidden());
        verifyNoInteractions(reviews);
        account(AUTHORIZED_FINANCE_USER);
        when(reviews.list(0)).thenReturn(new InvoiceReviews.Page(List.of(),false));
        mvc.perform(get(path).header("Authorization",bearer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        when(reviews.detail(8)).thenThrow(new ReviewPolicy.Hidden());
        mvc.perform(get(path+"/8").header("Authorization",bearer)).andExpect(status().isNotFound());
    }

    @Test void cannotSupplyReviewerOrActor() throws Exception {
        mvc.perform(post("/api/invoice-reviews/requests/8").header("Authorization",bearer)
                .contentType("application/json").content("""
                {"action":"REQUEST_FINANCE_REVIEW","reviewerId":"8"}
                """)).andExpect(status().isBadRequest());
        account(AUTHORIZED_FINANCE_USER);
        mvc.perform(post("/api/invoice-reviews/8/decisions").header("Authorization",bearer)
                .contentType("application/json").content("""
                {"actorId":"1","decision":"APPROVE","reason":"ok","evidenceVersion":"x"}
                """)).andExpect(status().isBadRequest());
        verifyNoInteractions(reviews,requests);
    }
}
