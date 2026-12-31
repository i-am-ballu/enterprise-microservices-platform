package com.resolveai.procurement.review;

import com.resolveai.procurement.review.SupplierConfirmationHistoryReader.Row;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;

import static com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import static com.resolveai.procurement.entity.SupplierConfirmationType.*;
import static org.assertj.core.api.Assertions.*;

class SupplierHistoryEvaluatorTest {
    private Row row(long id, int rev, Long prior) {
        return new Row(1, DELIVERY_CLAIM, "A", true, new Statement(id, rev, prior, BigDecimal.TEN, null));
    }

    private History assess(Row... rows) {
        return new SupplierHistoryEvaluator(List.of(rows)).evaluate(1, DELIVERY_CLAIM);
    }

    @Test
    void linkedGapsAndOrderIndependence() {
        var a = row(1, 2, null);
        var b = row(2, 5, 1L);
        var c = row(3, 9, 2L);
        var history = assess(c, a, b);
        assertThat(history).isEqualTo(assess(a, b, c));
        assertThat(history.statements()).containsExactly(a.value(), b.value(), c.value());
        assertThat(history.effective()).contains(c.value());
    }

    @ParameterizedTest
    @CsvSource({"1,1", "2,1", "3,99", "3,2"})
    void invalidSuccessorNeverFallsBack(int rev, long prior) {
        var result = assess(row(1, 2, null), row(2, rev, prior));
        assertThat(result.issues()).contains(Issue.INVALID_HISTORY);
        assertThat(result.effective()).isEmpty();
    }

    @Test
    void cycle() {
        var history = assess(row(1, 1, 2L), row(2, 2, 1L));
        assertThat(history.issues()).contains(Issue.INVALID_HISTORY);
        assertThat(history.effective()).isEmpty();
    }

    @Test
    void referenceAndSimulationMismatch() {
        var bad = new Row(1, DELIVERY_CLAIM, "a", false, row(2, 2, 1L).value());
        var history = assess(row(1, 1, null), bad);
        assertThat(history.issues()).containsExactly(Issue.INVALID_CONTEXT, Issue.INVALID_HISTORY);
        assertThat(history.effective()).isEmpty();
    }

    @Test
    void competingBranches() {
        var history = assess(row(1, 1, null), row(2, 2, 1L), row(3, 3, 1L));
        assertThat(history.issues()).contains(Issue.COMPETING_SUCCESSORS);
        assertThat(history.effective()).isEmpty();
    }

    @Test
    void independentClaimsNeverSummed() {
        var other = new Row(1, DELIVERY_CLAIM, "B", true, row(2, 1, null).value());
        var history = assess(row(1, 1, null), other);
        assertThat(history.issues()).containsExactly(Issue.MULTIPLE_STATEMENTS);
        assertThat(history.effective()).isEmpty();
    }

    @Test
    void wrongTypeInvalidatesBothEnds() {
        var other = new Row(1, DELIVERY_COMMITMENT, "A", true, row(2, 2, 1L).value());
        var history = new SupplierHistoryEvaluator(List.of(row(1, 1, null), other));
        assertThat(history.evaluate(1, DELIVERY_CLAIM).effective()).isEmpty();
        assertThat(history.evaluate(1, DELIVERY_COMMITMENT).effective()).isEmpty();
    }
}
