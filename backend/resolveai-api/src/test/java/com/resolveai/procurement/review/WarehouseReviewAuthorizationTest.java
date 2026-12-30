package com.resolveai.procurement.review;

import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.service.CurrentRoleGuard;
import com.resolveai.identity.service.UserInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;

import static com.resolveai.identity.entity.RoleCode.WAREHOUSE_MANAGER;
import static com.resolveai.procurement.entity.GoodsReceiptDocumentStatus.*;
import static com.resolveai.procurement.review.WarehouseReviewOutcome.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WarehouseReviewAuthorizationTest {
    final CurrentRoleGuard roles = mock(CurrentRoleGuard.class);
    final WarehouseReviewAuthorization guard = new WarehouseReviewAuthorization(roles);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @CsvSource({"PROCUREMENT_EXECUTIVE,true","AUTHORIZED_FINANCE_USER,true","WAREHOUSE_MANAGER,false"})
    void requiresActiveManager(RoleCode role, boolean active) {
        var user = new UserInfo(1L, "fixture", "Test", active, Set.of(role));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
        assertThatThrownBy(guard::authenticatedReviewer).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsAbsentUnauthenticatedAndSyntheticPrincipals() {
        assertThatThrownBy(guard::authenticatedReviewer).isInstanceOf(AccessDeniedException.class);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.unauthenticated("fixture", null));
        assertThatThrownBy(guard::authenticatedReviewer).isInstanceOf(AccessDeniedException.class);
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "AI", null, List.of(new SimpleGrantedAuthority("ROLE_WAREHOUSE_MANAGER"))));
        assertThatThrownBy(guard::authenticatedReviewer).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void independentReviewerRequiredOutsideSimulation() {
        var real = new GoodsReceiptNoteView(1, 2, 3, false, 4, POSTED, null, null, "A", 1);
        assertThatThrownBy(() -> guard.verify(4, real)).isInstanceOf(AccessDeniedException.class);
        guard.verify(5, real);
        verify(roles).requireActiveRole(5, WAREHOUSE_MANAGER);
    }

    @ParameterizedTest
    @CsvSource({"2,4,true","3,3,true","2,3,false"})
    void rejectsIncompatibleContext(long supplier, long order, boolean simulation) {
        var a = new GoodsReceiptNoteView(1, 2, 3, true, 4, POSTED, null, null, "A", 1);
        var b = new GoodsReceiptNoteView(2, supplier, order, simulation, 4, POSTED, null, null, "B", 1);
        assertThatIllegalArgumentException().isThrownBy(() -> a.validate(UNRESOLVED, b));
    }

    @ParameterizedTest
    @EnumSource(value = com.resolveai.procurement.entity.GoodsReceiptDocumentStatus.class,
            names = {"CANCELLED","REVERSED","REJECTED"})
    void cannotOverrideStatus(com.resolveai.procurement.entity.GoodsReceiptDocumentStatus status) {
        var a = new GoodsReceiptNoteView(1, 2, 3, true, 4, status, null, null, "A", 1);
        assertThatThrownBy(() -> a.validate(CONFIRMED_RECEIPT, null))
                .isInstanceOf(WarehouseReviewConflictException.class);
    }

    @Test
    void rejectsChainedAndWrongPredecessor() {
        var a = new GoodsReceiptNoteView(1, 2, 3, true, 4, POSTED, 2L, null, "A", 2);
        var b = new GoodsReceiptNoteView(2, 2, 3, true, 4, POSTED, 1L, null, "A", 1);
        var c = new GoodsReceiptNoteView(3, 2, 3, true, 4, POSTED, null, null, "A", 1);
        assertThatThrownBy(() -> a.validate(CONFIRMED_REPLACEMENT, b)).isInstanceOf(WarehouseReviewConflictException.class);
        assertThatThrownBy(() -> a.validate(CONFIRMED_REPLACEMENT, c)).isInstanceOf(WarehouseReviewConflictException.class);
    }
}
