package com.resolveai.audit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

// Real Spring transaction interception and JDBC transaction manager, no physical database.
class AuditProxyTest {
    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Transactions {}

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final Connection connection = mock(Connection.class);
    private final DataSource dataSource = mock(DataSource.class);
    private final AuditEventRepository events = mock(AuditEventRepository.class);
    private final AuditEventCommand command = new AuditEventCommand(3L, AuditActorType.USER, 2L,
            AuditAction.BUSINESS_CASE_CREATED, 3L, AuditEventCommand.newCorrelationId(), null, null);
    private TransactionTemplate tx;
    private AuditRecorder recorder;

    @BeforeEach
    void initialize() throws SQLException {
        when(connection.getAutoCommit()).thenReturn(true);
        when(dataSource.getConnection()).thenReturn(connection);
        var manager = new DataSourceTransactionManager(dataSource);
        tx = new TransactionTemplate(manager);
        context.registerBean(DataSourceTransactionManager.class, () -> manager);
        context.getBeanFactory().registerSingleton("events", events);
        context.register(Transactions.class, AuditRecordingService.class);
        context.refresh();
        recorder = context.getBean(AuditRecorder.class);
    }

    @AfterEach
    void close() {
        context.close();
    }

    @Test
    void outsideTransactionNeverOpensConnection() throws SQLException {
        assertThatThrownBy(() -> recorder.recordMandatory(command)).isInstanceOf(IllegalTransactionStateException.class);
        verify(dataSource, never()).getConnection();
        verifyNoInteractions(events);
    }

    @Test
    void oneCommitByOwnerOnly() throws SQLException {
        when(events.append(any())).thenReturn(42L);
        Long id = tx.execute(status -> {
            Long result = recorder.recordMandatory(command);
            assertThat(status.isRollbackOnly()).isFalse();
            return result;
        });
        assertThat(id).isEqualTo(42L);
        verify(dataSource).getConnection();
        verify(connection).commit();
        verify(connection, never()).rollback();
    }

    @Test
    void swallowedValidationErrorStillBlocksCommit() throws SQLException {
        assertThatThrownBy(() -> tx.executeWithoutResult(status ->
                assertThatIllegalArgumentException().isThrownBy(() -> recorder.recordMandatory(null))))
                .isInstanceOf(UnexpectedRollbackException.class);
        verify(connection).rollback();
        verify(connection, never()).commit();
    }

    @Test
    void storageErrorAbortsOwner() throws SQLException {
        var failure = new DataIntegrityViolationException("Audit insert failed");
        when(events.append(any())).thenThrow(failure);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> recorder.recordMandatory(command)))
                .isSameAs(failure);
        verify(connection).rollback();
        verify(connection, never()).commit();
    }
}
