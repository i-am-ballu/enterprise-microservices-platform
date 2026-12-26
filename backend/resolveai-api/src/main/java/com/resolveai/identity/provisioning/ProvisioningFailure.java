package com.resolveai.identity.provisioning;

import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

/** Only these fixed identifiers may cross the command's failure boundary. */
enum ProvisioningFailure {
    PROFILE_MISMATCH, UNSAFE_CONFIGURATION, DATASOURCE_URL_MISMATCH, INVALID_RUNTIME_ACCOUNT,
    JDBC_URL_MISMATCH, DATABASE_IDENTITY_MISMATCH, DATABASE_PORT_MISMATCH,
    AUTHENTICATED_ACCOUNT_MISMATCH, LOGIN_USERNAME_MISMATCH, DATABASE_IDENTITY_CHECK_FAILED,
    MISSING_DEMO_PASSWORD, INVALID_PASSWORD_POLICY, DUPLICATE_DEMO_PASSWORD,
    MISSING_BUSINESS_ROLE, ACCOUNT_CONSISTENCY_MISMATCH, PASSWORD_ENCODING_FAILED,
    DATABASE_PERMISSION_DENIED, DATABASE_CONSTRAINT_VIOLATION, PROVISIONING_OPERATION_FAILED,
    TRANSACTION_FAILED;

    IllegalStateException failure() {
        return new Rejection(this);
    }

    IllegalArgumentException invalidInput() {
        return new InvalidInput(this);
    }

    // Rebuild even known errors so suppressed exceptions cannot escape with a safe message.
    static IllegalStateException sanitize(Throwable error, ProvisioningFailure fallback) {
        for (int depth = 0; error != null && depth < 16; depth++, error = error.getCause()) {
            if (error instanceof Rejection rejection) {
                return rejection.code.failure();
            }
            if (error instanceof InvalidInput input) {
                return input.code.failure();
            }
            if (error instanceof DataIntegrityViolationException) {
                fallback = DATABASE_CONSTRAINT_VIOLATION;
            }
            if (error instanceof SQLException sql) {
                switch (sql.getErrorCode()) {
                    case 1044, 1045, 1142, 1143 -> { return DATABASE_PERMISSION_DENIED.failure(); }
                    case 1062, 1452, 3819 -> { return DATABASE_CONSTRAINT_VIOLATION.failure(); }
                }
            }
        }
        return fallback.failure();
    }

    private static final class Rejection extends IllegalStateException {
        private final ProvisioningFailure code;

        private Rejection(ProvisioningFailure code) {
            super("Demo provisioning failed: " + code.name());
            this.code = code;
        }
    }

    private static final class InvalidInput extends IllegalArgumentException {
        private final ProvisioningFailure code;

        private InvalidInput(ProvisioningFailure code) {
            super(code.name());
            this.code = code;
        }
    }
}
