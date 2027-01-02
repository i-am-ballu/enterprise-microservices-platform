package com.resolveai.approval;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import static com.resolveai.approval.ReviewPolicy.*;
import static com.resolveai.approval.ReviewPolicy.State.*;
import static com.resolveai.approval.ReviewPolicy.Decision.*;
import static com.resolveai.procurement.assessment.InvoiceReconciliation.Match.*;
import static org.assertj.core.api.Assertions.*;

class ReviewPolicyTest {
    private static final String VERSION = "a".repeat(64);

    private Command command(Decision action) {
        return new Command(action, "Verified against warehouse records", VERSION);
    }

    @Test void onlyUnderReviewCanReachTerminalState() {
        assertThat(transition(PENDING_REVIEW, command(START), VERSION, UNKNOWN)).isEqualTo(UNDER_REVIEW);
        assertThat(transition(UNDER_REVIEW, command(APPROVE), VERSION, MATCHED)).isEqualTo(APPROVED);
        assertThat(transition(UNDER_REVIEW, command(REJECT), VERSION, MISMATCH)).isEqualTo(REJECTED);
        for (var d : new Decision[]{APPROVE, REJECT}) {
            assertThatThrownBy(() -> transition(PENDING_REVIEW, command(d), VERSION, MATCHED)).isInstanceOf(Conflict.class);
        }
    }

    @Test void noReplayOrReversal() {
        for (var terminal : new State[]{APPROVED, REJECTED}) {
            for (var d : Decision.values()) {
                assertThatThrownBy(() -> transition(terminal, command(d), VERSION, MATCHED)).isInstanceOf(Conflict.class);
            }
        }
        assertThatThrownBy(() -> transition(UNDER_REVIEW, command(START), VERSION, MATCHED)).isInstanceOf(Conflict.class);
    }

    @Test void staleOrAmbiguousEvidenceCannotAuthorizeApproval() {
        for (var match : new com.resolveai.procurement.assessment.InvoiceReconciliation.Match[]{UNKNOWN, REVIEW_REQUIRED, MISMATCH}) {
            assertThatThrownBy(() -> transition(UNDER_REVIEW,command(APPROVE),VERSION,match)).isInstanceOf(Conflict.class);
        }
        assertThatThrownBy(() -> transition(UNDER_REVIEW,command(REJECT),"b".repeat(64),MATCHED)).isInstanceOf(Conflict.class);
    }

    @Test void requiresReasonAndCanonicalEvidenceVersion() {
        for (String note : new String[]{" ", "bad\ninput", "x".repeat(501)}) {
            assertThatThrownBy(() -> new Command(APPROVE, note, VERSION)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new Command(APPROVE,"ok","")).isInstanceOf(IllegalArgumentException.class);
        assertThat(command(APPROVE).toString()).doesNotContain("Verified");
    }

    @Test void anonymousActorFailsClosed() {
        assertThatThrownBy(() -> InvoiceReviews.actor(com.resolveai.identity.entity.RoleCode.AUTHORIZED_FINANCE_USER))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void monetaryChecksRequireDistinctIdentityAndConsistentExactAmounts() {
        var good = new com.resolveai.procurement.assessment.InvoiceReconciliation.Financial(
                "5","INV","2026-01-01","source","USD","10.0000","0.100000","10",true);
        assertThat(good.valid("100.0000")).isTrue();
        assertThat(good.valid("100.0001")).isFalse();
        for (var missing : new String[]{null,"ZZZ","XXX","usd"}) {
            assertThat(new com.resolveai.procurement.assessment.InvoiceReconciliation.Financial(
                    "5","INV","2026-01-01","source",missing,"10","1","10",true).valid("10")).isFalse();
        }
        assertThat(new com.resolveai.procurement.assessment.InvoiceReconciliation.Financial(
                "5","INV","2026-01-01","source","USD","10","1","10",false).valid("10")).isFalse();
        assertThat(new com.resolveai.procurement.assessment.InvoiceReconciliation.Financial(
                "5","INV","2026-01-01","source","USD","10","1",null,true).valid("10")).isFalse();
        assertThat(new com.resolveai.procurement.assessment.InvoiceReconciliation.Financial(
                "5","INV","2026-01-01","source","USD","10","1","11",true).valid("10")).isFalse();
    }
}
