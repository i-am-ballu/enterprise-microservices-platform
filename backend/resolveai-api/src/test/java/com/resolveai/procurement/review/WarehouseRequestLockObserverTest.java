package com.resolveai.procurement.review;

import com.resolveai.procurement.review.WarehouseRequestLockObserver.Dependency;
import com.resolveai.procurement.review.WarehouseRequestLockObserver.Scope;
import com.resolveai.procurement.review.WarehouseRequestLockObserver.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;

import static com.resolveai.procurement.review.DisposableWarehouseReviewIT.observeAndCollect;
import static org.assertj.core.api.Assertions.*;

/** Offline contract checks. No database, client subprocess, or Spring context. */
class WarehouseRequestLockObserverTest {
    private final Dependency edge = new Dependency(17, 23, Scope.REQUEST);
    private static final String ROW = String.join("\t",
            "501", "500", "23", "17", "LOCK WAIT", "RUNNING", "resolveai_v14_rehearsal",
            "warehouse_receipt_review", "uq_receipt_review_request", "RECORD", "RECORD",
            "WAITING", "GRANTED", "X,REC_NOT_GAP", "X,REC_NOT_GAP", "123", "117", "23", "17");

    @Test
    void exactEngineMapping() {
        assertThat(edge.matches(ROW)).isTrue();
        assertThat(edge.query()).contains("b.trx_mysql_thread_id=17 AND r.trx_mysql_thread_id=23",
                "x.engine_lock_id=w.requesting_engine_lock_id", "y.engine_lock_id=w.blocking_engine_lock_id",
                "x.engine_transaction_id=w.requesting_engine_transaction_id",
                "y.engine_transaction_id=w.blocking_engine_transaction_id",
                "y.object_schema=x.object_schema", "y.object_name=x.object_name", "y.index_name=x.index_name");
    }

    @Test
    void requesterAttributedToBothThreadsDoesNotHideTransactionOwnership() {
        String misattributed = ROW.replace("123\t117\t23\t17", "123\t123\t23\t23");
        assertThat(edge.matches(misattributed)).isTrue();
        assertThat(edge.matches(misattributed.replace("501\t500", "501\t501"))).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"0,NULL","1,501","1,0","2,24","3,18","4,RUNNING","5,LOCK WAIT",
            "6,other_schema","7,other_table","8,PRIMARY","9,TABLE","10,TABLE","11,GRANTED",
            "12,WAITING","13,NULL","14,NULL"})
    void rejectsInvalidMapping(int column, String value) {
        var fields = ROW.split("\t");
        fields[column] = value;
        assertThat(edge.matches(String.join("\t", fields))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "EOF", "1\t2", "READ_FAILED"})
    void rejectsMalformedRows(String row) {
        assertThatIllegalArgumentException().isThrownBy(() -> edge.matches(row));
    }

    @ParameterizedTest
    @CsvSource({"0,1","3,-2","2,2"})
    void rejectsInvalidConnections(long blocker, long waiter) {
        assertThatIllegalArgumentException().isThrownBy(() -> new Dependency(blocker, waiter, Scope.GRN));
    }

    @ParameterizedTest
    @ValueSource(strings = {"stale","rollback","replay"})
    void primaryKeyScenarios(String scenario) {
        var grn = new Dependency(17, 23, Scope.forScenario(scenario));
        assertThat(grn.matches(ROW)).isFalse();
        assertThat(grn.matches(ROW.replace("warehouse_receipt_review","goods_receipt_note")
                .replace("uq_receipt_review_request","PRIMARY"))).isTrue();
        assertThat(Scope.forScenario("different-grn")).isEqualTo(Scope.REQUEST);
    }

    @Test
    void deadlineCannotBeExtended() {
        assertThatThrownBy(() -> WarehouseRequestLockObserver.remaining(System.nanoTime() - 1))
                .isInstanceOf(TimeoutException.class);
    }

    @Test
    void observationFailureRetainsBothOutcomes() {
        var release = new CompletableFuture<Boolean>();
        var problem = new IOException("observer disconnected");
        var conflict = new WarehouseReviewConflictException("Request already used");
        var result = observeAndCollect(() -> { throw problem; }, release, true,
                release.thenApply(commit -> 41L), CompletableFuture.failedFuture(conflict));
        assertThat(release).isCompletedWithValue(true);
        assertThatThrownBy(result::verifyObservation).isSameAs(problem);
        assertThat(result.winner().id()).isEqualTo(41L);
        assertThat(result.contender().error()).isSameAs(conflict);
        result.verifyContender("different-grn");
        assertThatThrownBy(() -> result.verifyContender("stale")).isInstanceOf(AssertionError.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {1205,1213})
    void databaseErrorsCannotPassAsRequestConflicts(int code) {
        var result = observeAndCollect(() -> {}, new CompletableFuture<>(), true,
                CompletableFuture.completedFuture(1L),
                CompletableFuture.failedFuture(new SQLException("Request already used", "40001", code)));
        assertThatThrownBy(() -> result.verifyContender("different-grn")).isInstanceOf(AssertionError.class);
    }

    @Test
    void winnerFailureCannotHideContender() {
        var release = new CompletableFuture<Boolean>();
        var failure = new TimeoutException();
        var result = observeAndCollect(() -> { throw new AssertionError("missing edge"); }, release, false,
                CompletableFuture.failedFuture(failure), release.thenApply(commit -> 42L));
        assertThat(release).isCompletedWithValue(false);
        assertThat(result.winner().error()).isSameAs(failure);
        assertThat(result.contender().id()).isEqualTo(42L);
        assertThatThrownBy(result::verifyObservation).hasMessage("missing edge");
    }

    @ParameterizedTest
    @ValueSource(strings = {"V14_DISPOSABLE_AUTHORIZED","V14_L4_OBSERVER_AUTHORIZED","V14_DISPOSABLE_DIR",
            "V14_DISPOSABLE_PID","V14_DISPOSABLE_SERVER_UUID"})
    void requiresFreshExplicitAuthorization(String missing) {
        var env = new HashMap<String,String>();
        env.put("V14_DISPOSABLE_AUTHORIZED","YES");
        env.put("V14_L4_OBSERVER_AUTHORIZED","YES");
        env.put("V14_DISPOSABLE_DIR","/private/tmp/resolveai-v14-l4.abcdefgh");
        env.put("V14_DISPOSABLE_PID","12345");
        env.put("V14_DISPOSABLE_SERVER_UUID",java.util.UUID.randomUUID().toString());
        assertThat(Target.fresh(env).pid()).isEqualTo(12345);
        var original = env.remove(missing);
        assertThatIllegalStateException().isThrownBy(() -> Target.fresh(env));
        env.put(missing, original);
        env.put("V14_DISPOSABLE_SERVER_UUID", WarehouseRequestLockObserver.UUID);
        assertThatIllegalStateException().isThrownBy(() -> Target.fresh(env));
    }
}
