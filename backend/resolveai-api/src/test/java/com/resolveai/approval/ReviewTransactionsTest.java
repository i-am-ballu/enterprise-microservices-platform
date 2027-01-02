package com.resolveai.approval;

import com.resolveai.audit.*;
import com.resolveai.identity.service.*;
import com.resolveai.procurement.assessment.IncidentSourceLocks;
import com.resolveai.procurement.assessment.InvoiceReconciliation;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;
import java.util.Set;

import static com.resolveai.approval.ReviewPolicy.*;
import static com.resolveai.identity.entity.RoleCode.AUTHORIZED_FINANCE_USER;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewTransactionsTest {
    private final Connection connection = mock(Connection.class);
    private final DataSource data = mock(DataSource.class);
    private final ReviewStore store = mock(ReviewStore.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final CurrentRoleGuard roles = mock(CurrentRoleGuard.class);
    private final InvoiceReconciliation evidence = mock(InvoiceReconciliation.class);
    private final ReviewStore.Row row = new ReviewStore.Row(1,2,3,4,5,6,7,State.UNDER_REVIEW);
    private InvoiceReviews service;
    private Command command;

    @BeforeEach void setup() throws Exception {
        when(connection.getAutoCommit()).thenReturn(false);
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_REPEATABLE_READ);
        when(data.getConnection()).thenReturn(connection);
        var user = new UserInfo(8L,"reviewer","Reviewer",true,Set.of(AUTHORIZED_FINANCE_USER));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user,null,List.of(new SimpleGrantedAuthority("ROLE_AUTHORIZED_FINANCE_USER"))));
        var identities = mock(IdentityService.class);
        when(identities.getRoleCodes(8L)).thenReturn(user.roles());
        when(store.assigned(8,1L,false,0)).thenReturn(List.of(row));
        when(store.assigned(8,1L,true,0)).thenReturn(List.of(row));
        when(evidence.read(6,7)).thenReturn(new InvoiceReconciliation.Basis("6","7","9","EA",true,
                "2","15","1000.0000","1000.0000","1000.0000",InvoiceReconciliation.Match.MATCHED,
                List.of("16","17"), List.of(), List.of(),
                new InvoiceReconciliation.Financial("5","INV","2026-01-01","source","USD","1000","1","1000",true)));
        var owner = new ReviewTransactions(new DataSourceTransactionManager(data),audit,new JdbcTemplate(data));
        service = new InvoiceReviews(store, roles, identities, mock(IncidentSourceLocks.class),evidence,audit,owner,8);
        command = new Command(Decision.APPROVE,"Reconciled",service.detail(1).evidenceVersion());
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void successCommitsExactlyOnceAfterLinkedHistory() throws Exception {
        when(audit.recordMandatory(any())).thenReturn(42L);
        assertThat(service.decide(1,command).status()).isEqualTo(State.APPROVED);
        var order = inOrder(roles,store,audit,connection);
        order.verify(roles).requireActiveRole(8,AUTHORIZED_FINANCE_USER);
        order.verify(store).assigned(8,1L,true,0);
        order.verify(store).advance(row,8,State.APPROVED);
        order.verify(audit).recordMandatory(argThat(c -> c.actorUserId()==8 && c.entityId()==1
                && c.action()==AuditAction.INVOICE_APPROVED && c.source().id()==2));
        order.verify(store).append(eq(row),eq(8L),eq(State.APPROVED),eq("Reconciled"),contains("1000.0000"),eq(42L));
        order.verify(connection).commit();
    }

    @Test void auditFailureRollsBackTheStateChange() throws Exception {
        when(audit.recordMandatory(any())).thenThrow(new IllegalStateException("storage"));
        assertThatThrownBy(() -> service.decide(1,command)).isInstanceOf(IllegalStateException.class);
        verify(store).advance(row,8,State.APPROVED);
        verify(connection).rollback();
        verify(connection,never()).commit();
    }

    @Test void expiredAssignmentIsHiddenAndDenialRecordedOnlyAfterRollback() throws Exception {
        when(store.assigned(8,1L,true,0)).thenReturn(List.of());
        assertThatThrownBy(() -> service.decide(1,command)).isInstanceOf(Hidden.class);
        var order = inOrder(connection,audit);
        order.verify(connection).rollback();
        order.verify(audit).recordMandatory(argThat(c -> c.action()==AuditAction.INVOICE_REVIEW_DENIED
                && c.actorUserId()==8 && c.businessCaseId()==null));
        order.verify(connection).commit();
        verify(store,never()).advance(any(),anyLong(),any());
    }

    @Test void roleRevocationStopsAnAlreadyAuthenticatedReviewer() {
        doThrow(new AccessDeniedException("revoked")).when(roles).requireActiveRole(8,AUTHORIZED_FINANCE_USER);
        assertThatThrownBy(() -> service.decide(1,command)).isInstanceOf(AccessDeniedException.class);
        verify(store,never()).assigned(8,1L,true,0);
    }

    @Test void callerSnapshotIsRejected() {
        var outer = new TransactionTemplate(new DataSourceTransactionManager(data));
        outer.executeWithoutResult(tx -> assertThatThrownBy(() -> service.decide(1,command)).isInstanceOf(Conflict.class));
        verifyNoInteractions(audit);
    }
}
