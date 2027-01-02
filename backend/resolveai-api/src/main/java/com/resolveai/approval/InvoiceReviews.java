package com.resolveai.approval;

import com.resolveai.audit.*;
import com.resolveai.incident.detection.InvoiceReferral;
import com.resolveai.identity.entity.RoleCode;
import com.resolveai.identity.service.CurrentRoleGuard;
import com.resolveai.identity.service.IdentityService;
import com.resolveai.identity.service.UserInfo;
import com.resolveai.procurement.assessment.IncidentSourceLocks;
import com.resolveai.procurement.assessment.InvoiceReconciliation;
import com.resolveai.procurement.assessment.InvoiceReconciliation.Basis;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;

import static com.resolveai.approval.ReviewPolicy.*;
import static com.resolveai.audit.AuditAction.*;
import static com.resolveai.identity.entity.RoleCode.*;

@Service
public class InvoiceReviews {
    public record Summary(String reviewId, String invoiceId, State status) {}
    public record Page(List<Summary> items, boolean hasNext) {}
    public record History(String fromStatus, String toStatus, String reason, Instant at, String eventId, Basis evidence) {}
    public record Detail(Summary review, Basis evidence, String evidenceVersion, boolean financialChecksPassed, List<History> history) {}

    private final ReviewStore store;
    private final CurrentRoleGuard roles;
    private final IdentityService identities;
    private final IncidentSourceLocks locks;
    private final InvoiceReconciliation invoices;
    private final AuditRecorder audit;
    private final ReviewTransactions transactions;
    private final long reviewer;
    private final JsonMapper mapper = new JsonMapper();

    InvoiceReviews(ReviewStore store, CurrentRoleGuard roles, IdentityService identities, IncidentSourceLocks locks,
                   InvoiceReconciliation invoices, AuditRecorder audit, ReviewTransactions transactions,
                   @Value("${resolveai.approval.finance-user-id:0}") long reviewer) {
        this.store = store;
        this.roles = roles;
        this.identities = identities;
        this.locks = locks;
        this.invoices = invoices;
        this.audit = audit;
        this.transactions = transactions;
        this.reviewer = reviewer;
    }

    static long actor(RoleCode role) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof UsernamePasswordAuthenticationToken) || !auth.isAuthenticated()
                || !(auth.getPrincipal() instanceof UserInfo user) || !user.active()
                || user.userId() == null || user.userId() <= 0 || !user.roles().contains(role)
                || auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_" + role))) {
            throw new AccessDeniedException("Current role required");
        }
        return user.userId();
    }

    private long finance() {
        long actor = actor(AUTHORIZED_FINANCE_USER);
        if (!identities.getRoleCodes(actor).contains(AUTHORIZED_FINANCE_USER)) throw new AccessDeniedException("Inactive");
        return actor;
    }

    private ReviewStore.Row assigned(long id, long actor, boolean lock) {
        return store.assigned(actor, id, lock, 0).stream().findFirst().orElseThrow(Hidden::new);
    }

    private static Summary summary(ReviewStore.Row row) {
        return new Summary(Long.toString(row.id()), Long.toString(row.invoice()), row.status());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(long after) {
        var rows = store.assigned(finance(), null, false, after);
        return new Page(rows.stream().limit(50).map(InvoiceReviews::summary).toList(), rows.size() > 50);
    }

    private Basis reconcile(ReviewStore.Row row) {
        var basis = invoices.read(row.order(), row.line());
        if (!Long.toString(row.invoice()).equals(basis.invoiceId())) throw new Conflict();
        return basis;
    }

    private String version(Basis basis) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsBytes(basis)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail detail(long id) {
        var row = assigned(id, finance(), false);
        var basis = reconcile(row);
        return new Detail(summary(row), basis, version(basis), basis.financial().valid(basis.invoiced()), List.copyOf(store.history(id)));
    }

    private long event(Long parent, long actor, AuditAction action, long id, Long invoice) {
        Long event = audit.recordMandatory(new AuditEventCommand(parent, AuditActorType.USER, actor, action, id,
                AuditEventCommand.newCorrelationId(), invoice == null ? null :
                new AuditEventCommand.Source(AuditEntityType.PROCUREMENT_INVOICE, invoice), null));
        if (event == null || event <= 0) throw new IllegalStateException("Missing mandatory review audit");
        return event;
    }

    public Summary decide(long id, Command command) {
        return transactions.write(id, INVOICE_REVIEW_DENIED, () -> {
            long actor = actor(AUTHORIZED_FINANCE_USER);
            roles.requireActiveRole(actor, AUTHORIZED_FINANCE_USER);
            var row = assigned(id, actor, true);
            if (locks.lock(row.order(), row.line()).contains(actor)) throw new AccessDeniedException("Independent reviewer required");
            invoices.lock(row.order());
            var basis = reconcile(row);
            var next = transition(row.status(), command, version(basis), basis.match());
            if (command.decision() == Decision.APPROVE && !basis.financial().valid(basis.invoiced())) throw new Conflict();
            store.advance(row, actor, next);
            long event = event(row.parent(), actor, command.decision().audit, id, row.invoice());
            store.append(row, actor, next, command.reason(), mapper.writeValueAsString(basis), event);
            return new Summary(Long.toString(id), basis.invoiceId(), next);
        });
    }

    /** Only Incident Management can mint this validated, transaction-bound referral. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Summary request(InvoiceReferral referral) {
        long actor = actor(PROCUREMENT_EXECUTIVE);
        referral.requireCurrent(actor);
        long incident = referral.incident();
        long order = referral.order();
        long line = referral.line();
        long parent = referral.parent();
        if (reviewer <= 0 || reviewer == actor) throw new Conflict();
        roles.requireActiveRole(reviewer, AUTHORIZED_FINANCE_USER);
        if (referral.involved().contains(reviewer)) throw new AccessDeniedException("Independent reviewer required");
        var basis = invoices.read(order, line);
        long invoice = Long.parseLong(basis.invoiceId());
        var existing = store.existing(invoice);
        if (!existing.isEmpty()) {
            var row = existing.getFirst();
            if (row.incident() != incident || row.parent() != parent || row.requester() != actor
                    || row.order() != order || row.line() != line) throw new Conflict();
            return summary(row);
        }
        long id = store.create(invoice, incident, parent, actor, reviewer, order, line, mapper.writeValueAsString(basis));
        event(parent, actor, INVOICE_REVIEW_REQUESTED, id, invoice);
        return new Summary(Long.toString(id), basis.invoiceId(), State.PENDING_REVIEW);
    }
}
