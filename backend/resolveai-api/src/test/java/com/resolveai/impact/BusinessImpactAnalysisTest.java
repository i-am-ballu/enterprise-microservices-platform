package com.resolveai.impact;

import com.resolveai.procurement.assessment.ImpactSources;
import com.resolveai.procurement.assessment.ImpactSources.*;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.Issue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static com.resolveai.impact.ImpactAssessment.Reason.*;
import static com.resolveai.impact.ImpactAssessment.Status.*;
import static com.resolveai.impact.SupplyCalculation.*;
import static org.assertj.core.api.Assertions.*;

class BusinessImpactAnalysisTest {
    private static final Instant NOW = Instant.parse("2026-12-31T23:59:59.999Z");
    private static final History NONE = new History(List.of(), List.of(), Optional.empty());
    private final BusinessImpactAnalysis analysis = new BusinessImpactAnalysis();
    private final Balance stock = new Balance(1, new BigDecimal("700"), "EA", NOW, NOW);
    private final Demand demand = new Demand(2, 3, new BigDecimal("900"), "EA", NOW.plusSeconds(10), NOW);
    private List<Balance> balances = List.of(stock);
    private List<Demand> demands = List.of(demand);
    private List<Invoice> invoices = List.of(new Invoice(4, 5, new BigDecimal("1000"), NOW));
    private List<ImpactSources.Issue> issues = List.of();
    private boolean simulated = true;
    private Instant receipt = NOW.minusSeconds(60);
    private History commitments = NONE;

    private ImpactAssessment assess(String quantity) {
        var claim = new Statement(9, 1, null, new BigDecimal("1000"), null);
        var line = new Line(3, 6, "EA", new BigDecimal("1000"), Optional.ofNullable(quantity).map(BigDecimal::new),
                List.of(8L), new History(List.of(claim), List.of(), Optional.of(claim)), commitments);
        var facts = new ImpactSources(7, 3, 6, "EA", simulated, NOW, balances, demands, invoices,
                Optional.of(receipt), issues);
        return analysis.evaluate(10, 11, List.of(12L), line,
                quantity == null ? Reliability.INSUFFICIENT_EVIDENCE : Reliability.DETERMINATE,
                List.of(), List.of(), facts, line.received().map(q -> line.ordered().subtract(q).max(BigDecimal.ZERO)),
                line.received().filter(q -> q.signum() > 0 && q.compareTo(line.ordered()) < 0).isPresent());
    }

    @Test
    void demonstrationIsConditionalAndNeverAddsReceiptsToInclusiveStock() {
        var result = assess("700.0000");
        assertThat(result.position().claims().effective().orElseThrow().quantity()).isEqualByComparingTo("1000");
        assertThat(result.invoiceQuantity().orElseThrow()).isEqualByComparingTo("1000");
        assertThat(result.missing().orElseThrow()).isEqualByComparingTo("300");
        assertThat(result.partialDelivery()).isTrue();
        assertThat(result.status()).isEqualTo(UNKNOWN);
        assertThat(result.reasons()).contains(INBOUND_COMPLETENESS_UNKNOWN, ALLOCATION_UNVERIFIED);
        var demo = result.simulation().orElseThrow();
        assertThat(demo.status()).isEqualTo(SHORTAGE_IDENTIFIED);
        assertThat(demo.available()).isEqualByComparingTo("700");
        assertThat(demo.potentialShortage()).isEqualByComparingTo("200");
        assertThat(demo.assumptions()).contains(ImpactAssessment.Assumption.NO_OTHER_USABLE_INBOUND_BY_DEADLINE);
    }

    @Test
    void noAssumptionsOnLiveSources() {
        simulated = false;
        assertThat(assess("700").simulation()).isEmpty();
        assertThat(assess("700").status()).isEqualTo(UNKNOWN);
    }

    @Test
    void furtherReceiptRequiresIndependentNewObservation() {
        receipt = NOW.minusSeconds(1);
        balances = List.of(new Balance(1, stock.usable(), "EA", NOW.minusSeconds(2), NOW));
        var before = assess("1000");
        assertThat(before.missing().orElseThrow()).isZero();
        assertThat(before.reasons()).contains(STOCK_PREDATES_RECEIPT);
        assertThat(before.simulation()).isEmpty();
        balances = List.of(new Balance(2, new BigDecimal("1000"), "EA", NOW, NOW));
        var updated = assess("1000");
        assertThat(updated.simulation().orElseThrow().status()).isEqualTo(NO_SHORTAGE);
        assertThat(updated.status()).isEqualTo(UNKNOWN);
    }

    @Test
    void missingStockAndExplicitZeroAreDifferent() {
        balances = List.of();
        assertThat(assess("700").reasons()).contains(MISSING_STOCK);
        assertThat(assess("700").simulation()).isEmpty();
        balances = List.of(new Balance(2, BigDecimal.ZERO, "EA", NOW, NOW));
        assertThat(assess("700").simulation().orElseThrow().potentialShortage()).isEqualByComparingTo("900");
    }

    @Test
    void uncertainReceiptIsNeverZero() {
        assertThat(assess(null).missing()).isEmpty();
        assertThat(assess(null).simulation()).isEmpty();
        assertThat(assess("0").missing().orElseThrow()).isEqualByComparingTo("1000");
        assertThat(assess("1200").missing().orElseThrow()).isZero();
    }

    @Test
    void ambiguousCommitmentIsNeverUsableInbound() {
        commitments = new History(List.of(), List.of(Issue.COMPETING_SUCCESSORS), Optional.empty());
        var result = assess("700");
        assertThat(result.status()).isEqualTo(REVIEW_REQUIRED);
        assertThat(result.reasons()).contains(COMMITMENT_CONFLICT, INBOUND_COMPLETENESS_UNKNOWN);
        assertThat(result.simulation()).isEmpty();
    }

    @Test
    void promiseDoesNotProveAvailableSupply() {
        var promise = new Statement(14, 1, null, new BigDecimal("300"), demand.due());
        commitments = new History(List.of(promise), List.of(), Optional.of(promise));
        assertThat(assess("700").status()).isEqualTo(UNKNOWN);
        assertThat(assess("700").simulation().orElseThrow().available()).isEqualByComparingTo("700");
    }

    @Test
    void competingAllocationAndRepeatedRequirementsAreNotSummed() {
        demands = List.of(demand, new Demand(4, 3, BigDecimal.ONE, "EA", NOW, NOW),
                new Demand(5, 8, BigDecimal.ONE, "EA", demand.due(), NOW));
        var result = assess("700");
        assertThat(result.status()).isEqualTo(REVIEW_REQUIRED);
        assertThat(result.reasons()).contains(MULTIPLE_REQUIREMENTS, COMPETING_DEMAND);
        assertThat(result.simulation()).isEmpty();
        demands = demands.reversed();
        assertThat(assess("700")).isEqualTo(result);
    }

    @Test
    void anotherLineCannotSupplyDemand() {
        demands = List.of(new Demand(3, 7, BigDecimal.ONE, "EA", NOW, NOW));
        assertThat(assess("700").reasons()).contains(MISSING_REQUIREMENT);
        assertThat(assess("700").simulation()).isEmpty();
    }

    @Test
    void tiesNeverUseIdToSelectWinner() {
        balances = List.of(stock, new Balance(2, new BigDecimal("700.0000"), "EA", NOW, NOW));
        assertThat(assess("700").reasons()).contains(TIED_STOCK).doesNotContain(CONFLICTING_STOCK);
        assertThat(assess("700").simulation()).isEmpty();
        balances = List.of(stock, new Balance(3, BigDecimal.ONE, "EA", NOW, NOW));
        var conflict = assess("700");
        assertThat(conflict.status()).isEqualTo(REVIEW_REQUIRED);
        balances = balances.reversed();
        assertThat(assess("700")).isEqualTo(conflict);
    }

    @Test
    void preserveAllIndependentProblems() {
        balances = List.of(new Balance(2, BigDecimal.ONE, "KG", NOW.minusSeconds(86401), NOW));
        issues = List.of(ImpactSources.Issue.INCONSISTENT_CONTEXT);
        var result = assess(null);
        assertThat(result.reasons()).contains(SOURCE_CONFLICT, UNIT_MISMATCH, STALE_FOR_SIMULATION, RECEIPT_UNKNOWN);
        assertThat(result.status()).isEqualTo(REVIEW_REQUIRED);
        assertThat(result.simulation()).isEmpty();
    }

    @Test
    void pastDeadlineCannotBeReconstructed() {
        demands = List.of(new Demand(2, 3, BigDecimal.ONE, "EA", NOW.minusMillis(1), NOW));
        assertThat(assess("700").reasons()).contains(DEADLINE_PASSED);
        assertThat(assess("700").simulation()).isEmpty();
    }

    @Test
    void preservesInvoicesAndImmutableSources() {
        invoices = new ArrayList<>(List.of(invoices.getFirst(), new Invoice(7, 8, BigDecimal.ONE, NOW)));
        var result = assess("700");
        invoices.clear();
        assertThat(result.sources().invoices()).hasSize(2);
        assertThat(result.invoiceQuantity()).isEmpty();
        assertThatThrownBy(result.sources().invoices()::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(result.reasons()::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(result.simulation().orElseThrow().assumptions()::clear)
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest
    @CsvSource({"-1,0.0001","0,0.0001","1,200"})
    void deadlineIsInclusiveAndExact(long millis, String expected) {
        var arrival = new Arrival(8, 6, 3, new BigDecimal("199.9999"), "EA", demand.due().plusMillis(millis));
        var result = project(6, demand, stock, new AssumedInbound(List.of(arrival)));
        assertThat(result.shortage()).isEqualByComparingTo(expected);
    }

    @Test
    void rejectDuplicateAndAlreadyReflectedSupply() {
        var arrival = new Arrival(7, 6, 3, BigDecimal.TEN, "EA", NOW);
        assertThatIllegalArgumentException().isThrownBy(() -> new AssumedInbound(List.of(arrival, arrival)));
        assertThatIllegalArgumentException().isThrownBy(() -> project(6, demand, stock, new AssumedInbound(List.of(arrival))));
    }

    @Test
    void rejectIncompatibleInbound() {
        var arrival = new Arrival(7, 6, 3, BigDecimal.TEN, "KG", demand.due());
        assertThatIllegalArgumentException().isThrownBy(() -> project(6, demand, stock, new AssumedInbound(List.of(arrival))));
    }

    @Test
    void futureReceiptCannotSupportCurrentPosition() {
        issues = List.of(ImpactSources.Issue.FUTURE_RECEIPT);
        var result = assess("700");
        assertThat(result.position().received()).isEmpty();
        assertThat(result.missing()).isEmpty();
        assertThat(result.partialDelivery()).isFalse();
        assertThat(result.simulation()).isEmpty();
    }

    @Test
    void futureStatementDoesNotEraseVerifiedReceipt() {
        issues = List.of(ImpactSources.Issue.FUTURE_CLAIM);
        var result = assess("700");
        assertThat(result.position().claims().effective()).isEmpty();
        assertThat(result.position().received().orElseThrow()).isEqualByComparingTo("700");
        assertThat(result.partialDelivery()).isFalse();
    }

    @Test
    void matchingStockAndReceiptTimesDoNotEstablishSequence() {
        receipt = NOW;
        assertThat(assess("1000").simulation()).isEmpty();
    }

    @Test
    void staleStockAloneWithholdsSimulation() {
        receipt = NOW.minusSeconds(90000);
        balances = List.of(new Balance(2, BigDecimal.ONE, "EA", NOW.minusSeconds(86401), NOW));
        assertThat(assess("700").simulation()).isEmpty();
        balances = List.of(new Balance(2, BigDecimal.ONE, "EA", NOW.minusSeconds(86400), NOW));
        assertThat(assess("700").simulation()).isPresent();
    }

    @ParameterizedTest
    @CsvSource({"7,3","6,4"})
    void inboundMustBelongToProductAndLine(long product, long line) {
        var arrival = new Arrival(7, product, line, BigDecimal.ONE, "EA", demand.due());
        assertThatIllegalArgumentException().isThrownBy(() ->
                project(6, demand, stock, new AssumedInbound(List.of(arrival))));
    }
}
