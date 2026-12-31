package com.resolveai.incident.detection;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static com.resolveai.incident.detection.ProcurementDiscrepancyAssessment.*;
import static com.resolveai.incident.detection.ProcurementDiscrepancyAssessment.Finding.*;
import static com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import static org.assertj.core.api.Assertions.*;

class DeliveryDiscrepancyEvaluatorTest {
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static final History EMPTY = new History(List.of(), List.of(), Optional.empty());
    private static final History CONFLICT = new History(
            List.of(statement("500", 1), statement("900", 2)), List.of(Issue.MULTIPLE_STATEMENTS), Optional.empty());

    private static Statement statement(String amount, long offset) {
        return new Statement(10 + offset, 1, null, new BigDecimal(amount), NOW.plusMillis(offset));
    }

    private History single(String amount, long offset) {
        var row = statement(amount, offset);
        return new History(List.of(row), List.of(), Optional.of(row));
    }

    private Line line(String received, History claims, History promises) {
        return new Line(2, 20, "EA", new BigDecimal("1000"), Optional.ofNullable(received).map(BigDecimal::new),
                List.of(), claims, promises);
    }

    private Snapshot snapshot(Line... lines) {
        return new Snapshot(1, true, Reliability.DETERMINATE, List.of(), List.of(), List.of(lines));
    }

    private Result result(String received, History claims, History promises) {
        return DeliveryDiscrepancyEvaluator.evaluate(snapshot(line(received, claims, promises)), null, NOW)
                .lines().getFirst();
    }

    @ParameterizedTest
    @CsvSource({
            "0,NO_ELIGIBLE_RECEIPT,1000,0", "0.0001,PARTIALLY_RECEIVED,999.9999,0",
            "700,PARTIALLY_RECEIVED,300,0", "999.9999,PARTIALLY_RECEIVED,0.0001,0",
            "1000.0000,FULLY_RECEIVED,0,0", "1000.0001,OVER_RECEIVED,0,0.0001",
            "999999999999999.9999,OVER_RECEIVED,0,999999999998999.9999"
    })
    void positionAloneCannotEstablishFailure(String received, Position position, String open, String excess) {
        var r = result(received, EMPTY, EMPTY);
        assertThat(r.position()).isEqualTo(position);
        assertThat(r.outstanding().orElseThrow()).isEqualByComparingTo(open);
        assertThat(r.excess().orElseThrow()).isEqualByComparingTo(excess);
        assertThat(r.comparison()).isEqualTo(Comparison.NO_APPLICABLE_CLAIM);
        assertThat(r.findings()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "700,1000.0000,CLAIM_EXCEEDS_RECEIPT,300,true",
            "700,800,CLAIM_EXCEEDS_RECEIPT,100,false",
            "700,700.00,CLAIM_MATCHES_RECEIPT,0,false",
            "700,699.9999,CLAIM_BELOW_RECEIPT,-0.0001,false",
            "700,0,CLAIM_BELOW_RECEIPT,-700,false",
            "0,0,CLAIM_MATCHES_RECEIPT,0,false",
            "0,1000,CLAIM_EXCEEDS_RECEIPT,1000,false",
            "1000,1000,CLAIM_MATCHES_RECEIPT,0,false",
            "1200,1000,CLAIM_BELOW_RECEIPT,-200,false"
    })
    void claimWithPromiseIsStillOnlyAClaim(String received, String claim, Comparison comparison,
                                           String delta, boolean partial) {
        var r = result(received, single(claim, -1), EMPTY);
        assertThat(r.comparison()).isEqualTo(comparison);
        assertThat(r.claimMinusReceived().orElseThrow()).isEqualByComparingTo(delta);
        assertThat(r.findings().contains(PARTIAL_DELIVERY)).isEqualTo(partial);
        assertThat(r.timing()).isEqualTo(Timing.NO_APPLICABLE_COMMITMENT);
    }

    @ParameterizedTest
    @CsvSource({"1,COMMITMENT_PENDING", "0,COMMITMENT_DUE", "-1,COMMITMENT_ELAPSED"})
    void deadline(long offset, Timing expected) {
        var r = result("700", single("1000", 0), single("1000", offset));
        assertThat(r.timing()).isEqualTo(expected);
        assertThat(r.findings()).containsExactlyElementsOf(offset < 0
                ? List.of(PARTIAL_DELIVERY, POTENTIAL_DELAY) : List.of(PARTIAL_DELIVERY));
    }

    @ParameterizedTest
    @CsvSource({"700,700", "700,100", "1000,1200", "1200,1000"})
    void noDelayWhenPromiseOrOrderCovered(String received, String promised) {
        assertThat(result(received, EMPTY, single(promised, -1)).findings()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"REVIEW_REQUIRED", "INSUFFICIENT_EVIDENCE"})
    void missingIsNotZero(String status) {
        var snapshot = new Snapshot(1, true, Reliability.valueOf(status), List.of("NO_RECEIPT"),
                List.of(), List.of(line(null, single("1000", 1), single("1000", -1))));
        var r = DeliveryDiscrepancyEvaluator.evaluate(snapshot, null, NOW).lines().getFirst();
        assertThat(r.position()).isEqualTo(Position.UNDETERMINED);
        assertThat(r.outstanding()).isEmpty();
        assertThat(r.excess()).isEmpty();
        assertThat(r.claimMinusReceived()).isEmpty();
        assertThat(r.comparison()).isEqualTo(Comparison.INSUFFICIENT_RECEIPT_EVIDENCE);
        assertThat(r.timing()).isEqualTo(Timing.COMMITMENT_ELAPSED);
        assertThat(r.findings()).isEmpty();
    }

    @Test
    void ambiguityCannotSuppressQuantity() {
        var r = result("700", CONFLICT, CONFLICT);
        assertThat(r.position()).isEqualTo(Position.PARTIALLY_RECEIVED);
        assertThat(r.comparison()).isEqualTo(Comparison.AMBIGUOUS_CLAIMS);
        assertThat(r.timing()).isEqualTo(Timing.AMBIGUOUS_COMMITMENTS);
        assertThat(r.findings()).isEmpty();
    }

    @Test
    void independentLinesAndDefensiveCopies() {
        var first = new Line(1, 21, "KG", BigDecimal.ONE, Optional.of(BigDecimal.TEN), List.of(), EMPTY, EMPTY);
        var second = line("700", CONFLICT, EMPTY);
        var order = snapshot(second, first);
        var result = DeliveryDiscrepancyEvaluator.evaluate(order, null, NOW);
        assertThat(result).isEqualTo(DeliveryDiscrepancyEvaluator.evaluate(snapshot(first, second), null, NOW));
        assertThat(result.lines()).extracting(Result::source).containsExactly(first, second);
        assertThat(DeliveryDiscrepancyEvaluator.evaluate(order, 2L, NOW).lines()).containsExactly(result.lines().getLast());
        assertThatThrownBy(() -> result.lines().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> second.claims().statements().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> result.lines().getFirst().findings().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> DeliveryDiscrepancyEvaluator.evaluate(order, 3L, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectInconsistentOtherLineBeforeProjection() {
        var other = new Line(1, 21, "KG", BigDecimal.ONE, Optional.empty(), List.of(), EMPTY, EMPTY);
        assertThatThrownBy(() -> DeliveryDiscrepancyEvaluator.evaluate(snapshot(line("700", EMPTY, EMPTY), other), 2L, NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void clockPrecisionAndSourceErrors() {
        var clock = Clock.fixed(NOW.plusNanos(999999), ZoneOffset.UTC);
        var service = new ProcurementDiscrepancyDetectionService(id -> snapshot(line("700", EMPTY, EMPTY)), clock);
        assertThatThrownBy(() -> service.detect(1, null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.detect(0, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.detect(1, -1L)).isInstanceOf(IllegalArgumentException.class);
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(service.detect(1, null).evaluatedAt()).isEqualTo(NOW);
            var error = new DataAccessResourceFailureException("Unavailable");
            var failed = new ProcurementDiscrepancyDetectionService(id -> { throw error; });
            assertThatThrownBy(() -> failed.detect(1, null)).isSameAs(error);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }
}
