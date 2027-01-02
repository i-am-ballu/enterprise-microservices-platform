package com.resolveai.approval;

import com.resolveai.audit.AuditAction;
import com.resolveai.procurement.assessment.InvoiceReconciliation.Match;

import static com.resolveai.approval.ReviewPolicy.State.*;

public final class ReviewPolicy {
    private ReviewPolicy() {}

    public enum State { PENDING_REVIEW, UNDER_REVIEW, APPROVED, REJECTED }

    public enum Decision {
        START(PENDING_REVIEW, UNDER_REVIEW, AuditAction.INVOICE_REVIEW_STARTED),
        APPROVE(UNDER_REVIEW, APPROVED, AuditAction.INVOICE_APPROVED),
        REJECT(UNDER_REVIEW, REJECTED, AuditAction.INVOICE_REJECTED);

        final State from;
        final State to;
        final AuditAction audit;

        Decision(State from, State to, AuditAction audit) {
            this.from = from;
            this.to = to;
            this.audit = audit;
        }
    }

    public static final class Conflict extends RuntimeException {}
    public static final class Hidden extends RuntimeException {}

    public record Command(Decision decision, String reason, String evidenceVersion) {
        public Command {
            if (decision == null || reason == null || reason.isBlank() || reason.length() > 500
                    || reason.codePoints().anyMatch(Character::isISOControl)
                    || evidenceVersion == null || !evidenceVersion.matches("[a-f0-9]{64}")) {
                throw new IllegalArgumentException("Invalid decision");
            }
            reason = reason.strip();
        }

        @Override public String toString() { return "Decision[redacted]"; }
    }

    static State transition(State current, Command command, String version, Match match) {
        var action = command.decision();
        if (current != action.from || !version.equals(command.evidenceVersion())
                || action == Decision.APPROVE && match != Match.MATCHED) throw new Conflict();
        return action.to;
    }
}
