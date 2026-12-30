package com.resolveai.procurement.review;

import com.resolveai.identity.service.CurrentRoleGuard;
import com.resolveai.identity.service.UserInfo;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import static com.resolveai.identity.entity.RoleCode.WAREHOUSE_MANAGER;

@Component
class WarehouseReviewAuthorization {
    private final CurrentRoleGuard roles;

    WarehouseReviewAuthorization(CurrentRoleGuard roles) {
        this.roles = roles;
    }

    long authenticatedReviewer() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof UsernamePasswordAuthenticationToken) || !auth.isAuthenticated()
                || !(auth.getPrincipal() instanceof UserInfo user) || !user.active()
                || user.userId() == null || user.userId() <= 0 || !user.roles().contains(WAREHOUSE_MANAGER)
                || auth.getAuthorities().stream().noneMatch(a -> "ROLE_WAREHOUSE_MANAGER".equals(a.getAuthority()))) {
            throw new AccessDeniedException("Authenticated Warehouse Manager required");
        }
        return user.userId();
    }

    void verify(long actor, GoodsReceiptNoteView receipt) {
        if (!receipt.simulated() && receipt.creator() == actor) {
            throw new AccessDeniedException("Independent reviewer required");
        }
        roles.requireActiveRole(actor, WAREHOUSE_MANAGER);
    }
}
