package com.resolveai.investigation;

import com.resolveai.impact.BusinessImpactAnalysis;
import com.resolveai.impact.ImpactAssessment;
import com.resolveai.procurement.assessment.ImpactSources;
import com.resolveai.procurement.assessment.ImpactSources.*;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.*;
import com.resolveai.procurement.assessment.ProcurementDiscrepancySource.Issue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static com.resolveai.investigation.Investigation.*;
import static com.resolveai.investigation.Investigation.Kind.*;
import static com.resolveai.investigation.Investigation.Source.*;
import static com.resolveai.investigation.ResolutionPlanner.*;
import static com.resolveai.investigation.ResolutionPlanner.Action.*;
import static org.assertj.core.api.Assertions.*;

class InvestigationTest {
    private final Instant now = Instant.parse("2027-01-01T00:00:00Z");
    private final History none = new History(List.of(), List.of(), Optional.empty());
    private final Statement claim = new Statement(9, 1, null, new BigDecimal("1000"), null);
    private History claims = new History(List.of(claim), List.of(), Optional.of(claim));
    private final Demand demand = new Demand(10, 2, new BigDecimal("900"), "EA", now.plusSeconds(30), now);
    private List<Demand> demands = List.of(demand);
    private final Balance stock = new Balance(11, new BigDecimal("700"), "EA", now, now);
    private List<Balance> balances = List.of(stock);
    private List<Invoice> invoices = List.of(new Invoice(12, 13, new BigDecimal("1000"), now));
    private List<ImpactSources.Issue> issues = List.of();
    private List<Long> links = List.of(18L, 16L);
    private boolean simulated = true;
    private Reliability reliability = Reliability.DETERMINATE;
    private Instant latest = now.minusSeconds(1);

    private Investigation investigate(String received, String gap, boolean partial) {
        var sources = new ImpactSources(1, 2, 3, "EA", simulated, now, balances, demands, invoices,
                Optional.of(latest), issues);
        var line = new Line(2, 3, "EA", new BigDecimal("1000"), Optional.ofNullable(received).map(BigDecimal::new),
                List.of(4L), claims, none);
        return Investigation.explain(new BusinessImpactAnalysis().evaluate(14, 15, links, line, reliability,
                List.of(new Document(5, List.of(4L), List.of(6L), List.of()),
                        new Document(7, List.of(8L), List.of(), List.of())),
                reliability == Reliability.DETERMINATE ? List.of() : List.of("UNRESOLVED"),
                sources, Optional.ofNullable(gap).map(BigDecimal::new), partial));
    }

    private Investigation demo() { return investigate("700", "300", true); }

    private Finding find(String code) {
        return demo().findings().stream().filter(f -> f.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void discrepancyAndSimulationHaveSeparateAuthorityAndProvenance() {
        assertThat(demo().operationalStatus()).isEqualTo(ImpactAssessment.Status.UNKNOWN);
        var gap = find("PARTIAL_DELIVERY");
        assertThat(gap.kind()).isEqualTo(DISCREPANCY);
        assertThat(gap.quantity().orElseThrow().value()).isEqualByComparingTo("300");
        assertThat(gap.references()).contains(new Reference(SUPPLIER_CONFIRMATION, 9),
                new Reference(RECEIPT_LINE, 4), new Reference(WAREHOUSE_REVIEW, 6))
                .doesNotContain(new Reference(GRN, 7));
        var sim = find("SIMULATED_SHORTAGE_IDENTIFIED");
        assertThat(sim.kind()).isEqualTo(CONDITIONAL_ASSUMPTION);
        assertThat(sim.quantity().orElseThrow().value()).isEqualByComparingTo("200");
        assertThat(sim.reasons()).containsExactlyInAnyOrder("SNAPSHOT_STILL_USABLE",
                "NO_OTHER_USABLE_INBOUND_BY_DEADLINE", "NO_COMPETING_ALLOCATION");
        assertThat(sim.references()).contains(new Reference(INVENTORY_SNAPSHOT, 11),
                new Reference(PRODUCTION_REQUIREMENT, 10)).doesNotContain(new Reference(GRN, 5));
    }

    @Test
    void operationalDataNeverGeneratesSimulation() {
        simulated = false;
        assertThat(demo().findings()).extracting(Finding::kind).doesNotContain(CONDITIONAL_ASSUMPTION);
        assertThat(find("INBOUND_COMPLETENESS_UNKNOWN").quantity()).isEmpty();
        assertThat(find("CAUSE_UNCONFIRMED").kind()).isEqualTo(INSUFFICIENT_EVIDENCE);
    }

    @Test
    void historicalLinksSurviveReceiptCompletion() {
        var original = find("INCIDENT_RECORDED");
        latest = now;
        var updated = investigate("1000", "0", false);
        assertThat(updated.findings()).contains(original);
        assertThat(updated.findings()).extracting(Finding::code).contains("NO_CURRENT_GAP", "STOCK_PREDATES_RECEIPT")
                .doesNotContain("PARTIAL_DELIVERY", "SIMULATED_NO_SHORTAGE");
    }

    @Test
    void newBalanceOnlySupportsConditionalCoverage() {
        balances = List.of(new Balance(31, new BigDecimal("1000"), "EA", now, now));
        assertThat(investigate("1000", "0", false).findings()).filteredOn(f -> f.kind() == CONDITIONAL_ASSUMPTION)
                .singleElement().satisfies(f -> assertThat(f.code()).isEqualTo("SIMULATED_NO_SHORTAGE"));
    }

    @Test
    void ambiguousClaimsDoNotEraseCurrentReceiptFacts() {
        claims = new History(List.of(claim), List.of(Issue.INVALID_HISTORY), Optional.empty());
        var result = investigate("700","300",false);
        assertThat(result.findings()).extracting(Finding::code).contains("CLAIM_CONFLICT","ELIGIBLE_RECEIVED","OUTSTANDING")
                .doesNotContain("RECORDED_CLAIM","PARTIAL_DELIVERY");
        assertThat(find("CLAIM_CONFLICT").reasons()).containsExactly("INVALID_HISTORY");
    }

    @Test
    void missingClaimDoesNotEstablishFault() {
        claims = none;
        assertThat(investigate("700","300",false).findings()).extracting(Finding::code)
                .contains("CLAIM_UNAVAILABLE","CAUSE_UNCONFIRMED").doesNotContain("PARTIAL_DELIVERY");
    }

    @Test
    void unknownReceiptsAreNeverZero() {
        reliability = Reliability.INSUFFICIENT_EVIDENCE;
        assertThat(investigate(null,null,false).findings()).extracting(Finding::code)
                .contains("RECEIPT_UNKNOWN").doesNotContain("ELIGIBLE_RECEIVED","NO_CURRENT_GAP","OUTSTANDING");
    }

    @Test
    void unresolvedWarehouseReviewRetainsSourceReasons() {
        reliability = Reliability.REVIEW_REQUIRED;
        var result = investigate(null,null,false);
        assertThat(result.operationalStatus()).isEqualTo(ImpactAssessment.Status.REVIEW_REQUIRED);
        assertThat(result.findings()).filteredOn(f -> f.kind() == MANUAL_REVIEW_REQUIRED).singleElement()
                .satisfies(f -> {
                    assertThat(f.reasons()).containsExactly("UNRESOLVED");
                    assertThat(f.references()).contains(new Reference(WAREHOUSE_REVIEW, 6));
                });
    }

    @Test
    void missingInputsRemainSeparateFromConflicts() {
        balances = List.of();
        invoices = List.of();
        demands = List.of();
        issues = List.of(ImpactSources.Issue.INCONSISTENT_CONTEXT);
        assertThat(demo().findings()).extracting(Finding::code)
                .contains("MISSING_STOCK","MISSING_INVOICE","MISSING_REQUIREMENT","SOURCE_CONFLICT");
        assertThat(find("SOURCE_CONFLICT").kind()).isEqualTo(EVIDENCE_CONFLICT);
    }

    @Test
    void competingDemandIsCitedWithoutAttributingItToTargetLine() {
        demands = List.of(demand, new Demand(17, 19, BigDecimal.ONE, "EA", now, now));
        assertThat(find("COMPETING_DEMAND").references()).contains(new Reference(PRODUCTION_REQUIREMENT, 17));
        assertThat(demo().findings()).filteredOn(f -> f.code().equals("RECORDED_DEMAND")).hasSize(1);
    }

    @Test
    void conflictingBalancesRetainTheirOwnUnits() {
        balances = List.of(stock, new Balance(23, BigDecimal.ONE, "KG", now, now));
        assertThat(demo().findings()).extracting(Finding::code).contains("TIED_STOCK","UNIT_MISMATCH","CONFLICTING_STOCK");
        assertThat(demo().findings()).filteredOn(f -> f.code().equals("RECORDED_BALANCE"))
                .extracting(f -> f.quantity().orElseThrow().unit()).containsExactly("EA","KG");
    }

    @Test
    void invoiceQuantitiesRemainDistinctAndExact() {
        invoices = List.of(new Invoice(12, 25, new BigDecimal("0.0001"), now), invoices.getFirst());
        assertThat(demo().findings()).filteredOn(f -> f.code().equals("INVOICE_REQUEST"))
                .extracting(f -> f.quantity().orElseThrow().value()).containsExactly(new BigDecimal("1000"), new BigDecimal("0.0001"));
        assertThat(find("MULTIPLE_INVOICE_LINES").references()).contains(new Reference(INVOICE_LINE, 25));
    }

    @Test
    void orderingAndDeduplicationAreRepeatable() {
        var expected = demo();
        links = List.of(16L,18L,16L);
        assertThat(demo()).isEqualTo(expected);
    }

    @Test
    void outputCannotBeMutated() {
        assertThatThrownBy(() -> demo().findings().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> find("ORDERED").references().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> find("SIMULATED_SHORTAGE_IDENTIFIED").reasons().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void futureReceiptDoesNotLeakAnAuthoritativeGap() {
        issues = List.of(ImpactSources.Issue.FUTURE_RECEIPT);
        assertThat(demo().findings()).extracting(Finding::code)
                .contains("SOURCE_CONFLICT","RECEIPT_UNKNOWN").doesNotContain("PARTIAL_DELIVERY","ELIGIBLE_RECEIVED");
    }

    @Test
    void recommendationsUseSameSnapshotWithoutPromotingSimulatedShortage() {
        var view = demo();
        var plan = recommend(view);
        assertThat(plan).extracting(Step::action).containsExactly(PREPARE_CLARIFICATION, VERIFY_COVERAGE, REQUEST_FINANCE_REVIEW);
        assertThat(plan.getFirst().basis()).containsExactly("PARTIAL_DELIVERY", "RECORDED_CLAIM", "ELIGIBLE_RECEIVED");
        assertThat(plan.get(1).basis()).contains("SIMULATED_SHORTAGE_IDENTIFIED", "ALLOCATION_UNVERIFIED");
        var codes = view.findings().stream().map(Finding::code).toList();
        for (var step : plan) {
            assertThat(step.rationale()).isNotBlank();
            assertThat(codes).containsAll(step.basis());
        }
        assertThatThrownBy(plan::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(plan.getFirst().basis()::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void receiptCompletionRetiresClarificationButRetainsIndependentReviews() {
        latest = now;
        assertThat(recommend(investigate("1000", "0", false))).extracting(Step::action)
                .containsExactly(VERIFY_DELIVERY, REFRESH_STOCK, VERIFY_COVERAGE, REQUEST_FINANCE_REVIEW);
    }

    @Test
    void unreliableReceiptsSuppressSupplierContactAndVerification() {
        reliability = Reliability.REVIEW_REQUIRED;
        assertThat(recommend(demo())).extracting(Step::action)
                .contains(REVIEW_RECEIPTS).doesNotContain(PREPARE_CLARIFICATION, VERIFY_DELIVERY);
        assertThat(recommend(investigate(null, null, false))).extracting(Step::action)
                .contains(REVIEW_RECEIPTS).doesNotContain(CHECK_OPEN_BALANCE);
    }

    @Test
    void sourceConflictBlocksDownstreamAdvice() {
        issues = List.of(ImpactSources.Issue.FUTURE_RECEIPT);
        assertThat(recommend(demo())).extracting(Step::action).containsExactly(RECONCILE_SOURCES);
    }

    @Test
    void noClaimOrInvoiceDoesNotImplyFailureOrFinanceDecision() {
        claims = none;
        invoices = List.of();
        assertThat(recommend(investigate("700", "300", false))).extracting(Step::action)
                .containsExactly(CHECK_SUPPLIER_HISTORY, CHECK_OPEN_BALANCE, VERIFY_COVERAGE, LOCATE_INVOICE);
    }

    @Test
    void missingStockAndDemandRequireSeparateEvidence() {
        balances = List.of();
        demands = List.of();
        assertThat(recommend(demo())).extracting(Step::action)
                .containsSubsequence(REFRESH_STOCK, CHECK_DEMAND, VERIFY_COVERAGE);
    }
}
