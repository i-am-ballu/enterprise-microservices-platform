package com.resolveai.identity.provisioning;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import static com.resolveai.identity.provisioning.ProvisioningFailure.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProvisioningFailureTest {
    private final String marker = UUID.randomUUID().toString();

    @ParameterizedTest
    @CsvSource({
            "1142,DATABASE_PERMISSION_DENIED",
            "1062,DATABASE_CONSTRAINT_VIOLATION",
            "0,PROVISIONING_OPERATION_FAILED"
    })
    void translatesWrappedSqlErrorsWithoutTheirContents(int vendorCode, String code) {
        var wrapped = new RuntimeException(marker, new SQLException(marker, "HY000", vendorCode));
        assertSafe(sanitize(wrapped, PROVISIONING_OPERATION_FAILED), code);
    }

    @Test
    void stripsSuppressedCleanupErrorsAndPreservesTrustedCode() {
        var failure = AUTHENTICATED_ACCOUNT_MISMATCH.failure();
        failure.addSuppressed(new SQLException(marker));
        assertSafe(sanitize(new IllegalStateException(marker, failure), TRANSACTION_FAILED),
                "AUTHENTICATED_ACCOUNT_MISMATCH");
    }

    @Test
    void doesNotTrustMessagesFromOtherExceptions() {
        assertSafe(sanitize(new IllegalArgumentException(marker), TRANSACTION_FAILED), "TRANSACTION_FAILED");
        assertSafe(sanitize(new DataIntegrityViolationException(marker), TRANSACTION_FAILED),
                "DATABASE_CONSTRAINT_VIOLATION");
    }

    @Test
    void retainsPasswordFailureAcrossTransactionBoundary() {
        var rejection = sanitize(INVALID_PASSWORD_POLICY.invalidInput(), PROVISIONING_OPERATION_FAILED);
        assertSafe(sanitize(rejection, TRANSACTION_FAILED), "INVALID_PASSWORD_POLICY");
    }

    @Test
    void driverFailureDoesNotReachHibernateWithRawDetails() throws SQLException {
        var connection = mock(Connection.class);
        when(connection.getMetaData()).thenThrow(new SQLException(marker));
        var error = catchThrowableOfType(IllegalStateException.class,
                () -> DemoDatabaseGuard.checkConnection(connection, "resolveai_app"));
        assertSafe(error, "DATABASE_IDENTITY_CHECK_FAILED");
    }

    private void assertSafe(IllegalStateException error, String code) {
        assertThat(error).hasMessage("Demo provisioning failed: " + code).hasNoCause();
        assertThat(error.getSuppressed()).isEmpty();
        assertThat(error.toString()).doesNotContain(marker);
    }
}
