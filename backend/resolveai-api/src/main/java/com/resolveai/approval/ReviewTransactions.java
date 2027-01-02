package com.resolveai.approval;

import com.resolveai.audit.*;
import com.resolveai.identity.service.UserInfo;
import com.resolveai.procurement.assessment.InvoiceReconciliation;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Connection;
import java.util.function.Supplier;
import static com.resolveai.approval.ReviewPolicy.*;

/** Every command owns its snapshot. A rejected command is audited only after rollback. */
@Service
public class ReviewTransactions {
    private final TransactionTemplate owner;
    private final AuditRecorder audit;
    private final JdbcTemplate jdbc;

    public ReviewTransactions(PlatformTransactionManager manager, AuditRecorder audit, JdbcTemplate jdbc) {
        this.audit = audit;
        this.jdbc = jdbc;
        owner = new TransactionTemplate(manager);
        owner.setIsolationLevel(TransactionTemplate.ISOLATION_REPEATABLE_READ);
        owner.setTimeout(30);
    }

    public InvoiceReviews.Summary write(long target, AuditAction denial, Supplier<InvoiceReviews.Summary> operation) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) throw new Conflict();
        try {
            return owner.execute(tx -> {
                jdbc.execute((ConnectionCallback<Void>) c -> {
                    if (!tx.isNewTransaction() || c.getAutoCommit() || c.isReadOnly()
                            || c.getTransactionIsolation() != Connection.TRANSACTION_REPEATABLE_READ) {
                        throw new IllegalStateException("Fresh writable snapshot required");
                    }
                    return null;
                });
                return operation.get();
            });
        } catch (AccessDeniedException | Hidden | Conflict | InvoiceReconciliation.UnsupportedInvoice denied) {
            // The rejected transaction has ended. Retain only the attempted target, never caller text.
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth instanceof UsernamePasswordAuthenticationToken && auth.isAuthenticated()
                    && auth.getPrincipal() instanceof UserInfo user && user.userId() != null && user.userId() > 0) {
                owner.executeWithoutResult(tx -> audit.recordMandatory(new AuditEventCommand(null,
                        AuditActorType.USER, user.userId(), denial, target, AuditEventCommand.newCorrelationId(), null, null)));
            }
            throw denied;
        }
    }

}
