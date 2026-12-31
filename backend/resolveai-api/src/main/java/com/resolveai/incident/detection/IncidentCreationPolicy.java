package com.resolveai.incident.detection;

import com.resolveai.identity.service.UserInfo;
import com.resolveai.incident.entity.DeliveryIncident;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static com.resolveai.identity.entity.RoleCode.PROCUREMENT_EXECUTIVE;
import static com.resolveai.incident.detection.DeliveryIncidentCreator.Status.NO_SUPPORTED_DISCREPANCY;
import static com.resolveai.incident.detection.ProcurementDiscrepancyAssessment.Finding.PARTIAL_DELIVERY;
import static com.resolveai.incident.entity.DeliveryIncidentStatus.OPEN;
import static com.resolveai.procurement.assessment.ProcurementDiscrepancySource.Reliability.*;

final class IncidentCreationPolicy {
    static long actor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof UsernamePasswordAuthenticationToken) || !auth.isAuthenticated()
                || !(auth.getPrincipal() instanceof UserInfo user) || !user.active()
                || user.userId() == null || user.userId() <= 0 || !user.roles().contains(PROCUREMENT_EXECUTIVE)
                || auth.getAuthorities().stream().noneMatch(a -> "ROLE_PROCUREMENT_EXECUTIVE".equals(a.getAuthority()))) {
            throw new AccessDeniedException("Authenticated Procurement Executive required");
        }
        return user.userId();
    }

    static Optional<DeliveryIncident> candidate(List<DeliveryIncident> history, long order, long line) {
        DeliveryIncident open = null;
        for (var item : history) {
            if (item.getPurchaseOrderId() != order || item.getPoLineId() == null) {
                throw new IllegalStateException("Overlapping or invalid incident scope");
            }
            if (item.getPoLineId() != line) continue;
            if (item.getStatus() != OPEN || open != null
                    || item.getIncidentType() != com.resolveai.incident.entity.DeliveryIncidentType.PARTIAL_DELIVERY) {
                throw new IllegalStateException("Ambiguous incident or unsupported recurrence");
            }
            open = item;
        }
        return Optional.ofNullable(open);
    }

    static Optional<DeliveryIncidentCreator.Status> blocked(ProcurementDiscrepancyAssessment result, long line) {
        if (result.lines().size() != 1 || result.lines().getFirst().source().lineId() != line) {
            throw new IllegalStateException("Invalid detection scope");
        }
        var item = result.lines().getFirst();
        if (result.receiptStatus() == REVIEW_REQUIRED || !item.source().claims().issues().isEmpty()) {
            return Optional.of(DeliveryIncidentCreator.Status.REVIEW_REQUIRED);
        }
        if (result.receiptStatus() == INSUFFICIENT_EVIDENCE || item.source().claims().effective().isEmpty()) {
            return Optional.of(DeliveryIncidentCreator.Status.INSUFFICIENT_EVIDENCE);
        }
        return item.findings().contains(PARTIAL_DELIVERY) ? Optional.empty() : Optional.of(NO_SUPPORTED_DISCREPANCY);
    }
}
