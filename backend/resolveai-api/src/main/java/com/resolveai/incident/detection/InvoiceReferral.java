package com.resolveai.incident.detection;

import com.resolveai.approval.InvoiceReviews;
import com.resolveai.approval.ReviewPolicy;
import com.resolveai.approval.ReviewTransactions;
import com.resolveai.audit.AuditAction;
import com.resolveai.identity.service.CurrentRoleGuard;
import com.resolveai.investigation.Investigation;
import com.resolveai.investigation.ResolutionPlanner;
import com.resolveai.procurement.assessment.IncidentSourceLocks;
import com.resolveai.procurement.assessment.InvoiceReconciliation;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Set;

import static com.resolveai.identity.entity.RoleCode.PROCUREMENT_EXECUTIVE;

/** An in-process capability, never deserialized from HTTP. */
public final class InvoiceReferral {
    private record Scope(long order, long line, long parent) {}
    private final long incident;
    private final long creator;
    private final Scope scope;
    private final Set<Long> involved;
    private final Object transaction;

    private InvoiceReferral(long incident, long creator, Scope scope, Set<Long> involved) {
        this.incident = incident;
        this.creator = creator;
        this.scope = scope;
        this.involved = Set.copyOf(involved);
        transaction = TransactionSynchronizationManager.getResourceMap().values().stream()
                .filter(org.springframework.jdbc.datasource.ConnectionHolder.class::isInstance)
                .findFirst().orElseThrow();
    }

    public void requireCurrent(long actor) {
        if (creator != actor || !TransactionSynchronizationManager.getResourceMap().containsValue(transaction)) {
            throw new AccessDeniedException("Invalid referral");
        }
    }

    public long incident() { return incident; }
    public long order() { return scope.order(); }
    public long line() { return scope.line(); }
    public long parent() { return scope.parent(); }
    public Set<Long> involved() { return involved; }

    @Service
    public static class Requests {
        private final InvoiceReviews reviews;
        private final JdbcTemplate jdbc;
        private final IncidentImpactService impacts;
        private final IncidentSourceLocks locks;
        private final InvoiceReconciliation invoices;
        private final CurrentRoleGuard roles;
        private final ReviewTransactions transactions;

        public Requests(InvoiceReviews reviews, JdbcTemplate jdbc, IncidentImpactService impacts,
                        IncidentSourceLocks locks, InvoiceReconciliation invoices,
                        CurrentRoleGuard roles, ReviewTransactions transactions) {
            this.reviews = reviews;
            this.jdbc = jdbc;
            this.impacts = impacts;
            this.locks = locks;
            this.invoices = invoices;
            this.roles = roles;
            this.transactions = transactions;
        }

        private Scope scope(long id, long actor, boolean lock) {
            return jdbc.query("""
                    SELECT i.purchase_order_id,i.po_line_id,i.business_case_id FROM delivery_incident i
                    JOIN business_case b ON b.business_case_id=i.business_case_id
                    WHERE i.delivery_incident_id=? AND b.created_by_user_id=? AND i.po_line_id IS NOT NULL
                    AND i.status='OPEN' AND b.status='OPEN' AND i.incident_type='PARTIAL_DELIVERY'
                    """ + (lock ? " FOR SHARE" : ""),
                    (r,n) -> new Scope(r.getLong(1), r.getLong(2), r.getLong(3)), id, actor)
                    .stream().findFirst().orElse(null);
        }

        public InvoiceReviews.Summary create(long id) {
            // A routing hint outside the command snapshot avoids taking incident locks before the GRN range.
            Scope hint;
            try {
                hint = scope(id, IncidentCreationPolicy.actor(), false);
            } catch (AccessDeniedException denied) {
                return transactions.write(id, AuditAction.INVOICE_REQUEST_DENIED, () -> { throw denied; });
            }
            return transactions.write(id, AuditAction.INVOICE_REQUEST_DENIED, () -> {
                long actor = IncidentCreationPolicy.actor();
                roles.requireActiveRole(actor, PROCUREMENT_EXECUTIVE);
                if (hint == null) throw new ReviewPolicy.Hidden();
                var involved = locks.lock(hint.order(), hint.line());
                if (involved.contains(actor)) throw new AccessDeniedException("Independent requester required");
                invoices.lock(hint.order());
                if (!hint.equals(scope(id, actor, true))) throw new ReviewPolicy.Hidden();
                var impact = impacts.assess(id);
                if (impact.caseId() != hint.parent() || impact.sources().line() != hint.line()
                        || impact.sources().order() != hint.order()
                        || ResolutionPlanner.recommend(Investigation.explain(impact)).stream()
                        .noneMatch(step -> step.action() == ResolutionPlanner.Action.REQUEST_FINANCE_REVIEW)) {
                    throw new ReviewPolicy.Conflict();
                }
                return reviews.request(new InvoiceReferral(id, actor, hint, involved));
            });
        }
    }
}
