package com.resolveai.procurement.review;

import com.resolveai.procurement.entity.GoodsReceiptDocumentStatus;
import com.resolveai.procurement.entity.GoodsReceiptLineStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Stream;

import static com.resolveai.procurement.entity.GoodsReceiptDocumentStatus.*;
import static com.resolveai.procurement.review.ReceiptAssessment.Status.*;
import static com.resolveai.procurement.review.ReceiptSnapshot.*;
import static com.resolveai.procurement.review.WarehouseReviewOutcome.*;
import static com.resolveai.procurement.review.WarehouseReviewReason.*;
import static org.assertj.core.api.Assertions.*;

class ReceiptEvaluatorTest {
    private final LocalDate date = LocalDate.of(2026, 1, 1);
    private final List<Item> items = new ArrayList<>(List.of(new Item(10, 11, "EA", new BigDecimal("1000"), true)));
    private final List<Header> headers = new ArrayList<>();
    private final List<Entry> entries = new ArrayList<>();
    private final List<Review> reviews = new ArrayList<>();

    private void add(long id, String quantity) {
        add(id, quantity, POSTED, null, null);
    }

    private void add(long id, String quantity, GoodsReceiptDocumentStatus status, Long prior, Long duplicate) {
        headers.add(new Header(new GoodsReceiptNoteView(id, 2, 1, true, 40, status, prior, duplicate,
                "G" + id, 1), date, date.atStartOfDay(), "ref" + id, id));
        entries.add(new Entry(id, id, 1, 10, new BigDecimal(quantity), GoodsReceiptLineStatus.POSTED, null));
    }

    private void review(long id, int revision, WarehouseReviewOutcome outcome, WarehouseReviewReason reason, Long other) {
        var decision = new ReceiptAssessment.Decision(id * 10 + revision, revision, outcome, reason, other);
        reviews.add(new Review(id, decision, true, 30, null, true));
    }

    private ReceiptAssessment assess(Long line) {
        return ReceiptEvaluator.assess(new ReceiptSnapshot(1, 2, true, true, items, headers, entries, reviews), line);
    }

    private void quantity(String expected) {
        var result = assess(null);
        assertThat(result.status()).isEqualTo(DETERMINATE);
        assertThat(result.lines().getFirst().received().orElseThrow()).isEqualByComparingTo(expected);
    }

    private void held(ReceiptAssessment.Status status) {
        var result = assess(null);
        assertThat(result.status()).isEqualTo(status);
        assertThat(result.lines()).allSatisfy(line -> assertThat(line.received()).isEmpty());
    }

    @Test
    void partialReceipt() {
        add(1, "700");
        quantity("700");
    }

    @ParameterizedTest
    @CsvSource({"300,1000", "400,1100", "700,1400", "0.0001,700.0001"})
    void independentReceipts(String second, String total) {
        add(1, "700");
        add(2, second);
        quantity(total);
    }

    static Stream<Arguments> statuses() {
        return Arrays.stream(GoodsReceiptDocumentStatus.values()).flatMap(d ->
                Arrays.stream(GoodsReceiptLineStatus.values()).map(l -> Arguments.of(d, l)));
    }

    @ParameterizedTest
    @MethodSource("statuses")
    void bothStatusesMustQualify(GoodsReceiptDocumentStatus document, GoodsReceiptLineStatus line) {
        add(1, "700", document, null, null);
        entries.set(0, new Entry(1, 1, 1, 10, new BigDecimal("700"), line, null));
        var allowed = Set.of("ACCEPTED", "POSTED");
        quantity(allowed.contains(document.name()) && allowed.contains(line.name()) ? "700" : "0");
    }

    @Test
    void noHistoryIsUnknown() {
        held(ReceiptAssessment.Status.INSUFFICIENT_EVIDENCE);
    }

    @Test
    void cancelledAddition() {
        add(1, "700");
        add(2, "300", CANCELLED, null, null);
        quantity("700");
    }

    @Test
    void decisionCannotReviveCancelledDocument() {
        add(1, "300", CANCELLED, null, null);
        review(1, 1, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, null);
        held(REVIEW_REQUIRED);
        assertThat(assess(null).lines().getFirst().confirmedSubtotal()).isZero();
    }

    @Test
    void duplicateDecision() {
        add(1, "700");
        add(2, "700");
        review(2, 1, CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, 1L);
        quantity("700");
    }

    @Test
    void explicitSourceDuplicate() {
        add(1, "700");
        add(2, "700", ACCEPTED, null, 1L);
        quantity("700");
    }

    @Test
    void replacementRequiresDecisionAndIsNotDelta() {
        add(1, "700");
        add(2, "800", ACCEPTED, 1L, null);
        held(REVIEW_REQUIRED);
        review(2, 1, CONFIRMED_REPLACEMENT, CORRECTION_VERIFIED, 1L);
        quantity("800");
    }

    @Test
    void rejectedAttemptPreservesOriginal() {
        add(1, "700");
        add(2, "800", REJECTED, null, null);
        review(2, 1, REJECTED_CORRECTION, CORRECTION_REJECTED, 1L);
        quantity("700");
    }

    @Test
    void conflictAndMissingEvidence() {
        add(1, "700");
        add(2, "800");
        review(2, 1, UNRESOLVED, CONFLICTING_RECEIPT_DETAILS, 1L);
        held(REVIEW_REQUIRED);
        add(3, "100");
        entries.removeLast();
        held(REVIEW_REQUIRED);
        assertThat(assess(null).reasons()).contains(ReceiptAssessment.Reason.CONFLICTING_RECEIPT_DETAILS,
                ReceiptAssessment.Reason.INCOMPLETE_DOCUMENT);
    }

    @Test
    void missingEvidenceDoesNotPublishKnownSubtotal() {
        add(1, "700");
        add(2, "800");
        review(2, 1, WarehouseReviewOutcome.INSUFFICIENT_EVIDENCE, MISSING_REQUIRED_EVIDENCE, null);
        held(ReceiptAssessment.Status.INSUFFICIENT_EVIDENCE);
        assertThat(assess(null).lines().getFirst().confirmedSubtotal()).isEqualByComparingTo("700");
    }

    @Test
    void missingRequiredFields() {
        add(1, "700");
        var h = headers.getFirst();
        headers.set(0, new Header(h.source(), null, h.recorded(), "", 1));
        held(ReceiptAssessment.Status.INSUFFICIENT_EVIDENCE);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void invalidLatestReasonOrGapNeverFallsBack(int revision) {
        add(1, "700");
        review(1, 1, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, null);
        review(1, revision, CONFIRMED_RECEIPT, revision == 2 ? DUPLICATE_DOCUMENT : RECEIPT_VERIFIED, null);
        held(REVIEW_REQUIRED);
        assertThat(assess(null).documents().getFirst().effective()).isEmpty();
    }

    @Test
    void duplicateCannotBeReversedOrRetargeted() {
        add(1, "700");
        add(2, "700");
        add(3, "300");
        review(2, 1, CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, 1L);
        review(2, 2, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, null);
        held(REVIEW_REQUIRED);
        reviews.removeLast();
        review(2, 2, CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, 3L);
        held(REVIEW_REQUIRED);
    }

    @Test
    void deterministicContiguousHistoryAndImmutableResult() {
        add(2, "300");
        add(1, "700");
        review(1, 2, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, null);
        review(1, 1, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, null);
        var before = assess(null);
        Collections.reverse(headers);
        Collections.reverse(entries);
        Collections.reverse(reviews);
        quantity("1000");
        assertThat(before).isEqualTo(assess(null));
        assertThatThrownBy(before.lines()::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(before.documents().getFirst().history()::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void unrelatedUnitsAndCompleteDocumentScope() {
        items.add(new Item(20, 22, "KG", BigDecimal.TEN, true));
        add(1, "700");
        entries.add(new Entry(2, 1, 1, 20, BigDecimal.ONE, GoodsReceiptLineStatus.POSTED, "A"));
        assertThat(assess(null).lines()).extracting(ReceiptAssessment.Line::unit).containsExactly("EA", "KG");
        assertThat(assess(20L).lines().getFirst().received()).contains(BigDecimal.ONE);
        entries.add(new Entry(3, 1, 1, 20, BigDecimal.TEN, GoodsReceiptLineStatus.POSTED, "A"));
        assertThat(assess(10L).status()).isEqualTo(REVIEW_REQUIRED);
        assertThat(assess(10L).lines().getFirst().received()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void chainsAndCycles(boolean correction) {
        add(1, "700");
        add(2, "800", POSTED, correction ? 1L : null, correction ? null : 1L);
        add(3, "900", POSTED, correction ? 2L : null, correction ? null : 2L);
        if (correction) {
            review(2, 1, CONFIRMED_REPLACEMENT, CORRECTION_VERIFIED, 1L);
            review(3, 1, CONFIRMED_REPLACEMENT, CORRECTION_VERIFIED, 2L);
        }
        held(REVIEW_REQUIRED);
        headers.removeFirst();
        entries.removeFirst();
        add(1, "700", POSTED, correction ? 3L : null, correction ? null : 3L);
        held(REVIEW_REQUIRED);
    }

    @Test
    void competingReplacements() {
        add(1, "700");
        for (long i = 2; i <= 3; i++) {
            add(i, "800", ACCEPTED, 1L, null);
            review(i, 1, CONFIRMED_REPLACEMENT, CORRECTION_VERIFIED, 1L);
        }
        held(REVIEW_REQUIRED);
    }

    @Test
    void mixedSimulation() {
        add(1, "700");
        items.set(0, new Item(10, 11, "EA", BigDecimal.TEN, false));
        held(REVIEW_REQUIRED);
    }

    @Test
    void missingTarget() {
        add(1, "700", POSTED, null, 88L);
        held(REVIEW_REQUIRED);
    }

    @Test
    void noSilentCrossOrderProjection() {
        assertThatThrownBy(() -> assess(999L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectedAttemptMissingLinesNeverInvalidatesOriginal() {
        add(1, "700");
        add(2, "800", REJECTED, null, null);
        entries.removeLast();
        review(2, 1, REJECTED_CORRECTION, CORRECTION_REJECTED, 1L);
        held(ReceiptAssessment.Status.INSUFFICIENT_EVIDENCE);
        assertThat(assess(null).lines().getFirst().confirmedSubtotal()).isEqualByComparingTo("700");
    }

    @Test
    void laterUnresolvedObservationHoldsPriorConfirmation() {
        add(1, "700");
        review(1, 1, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, null);
        review(1, 2, UNRESOLVED, CONFLICTING_RECEIPT_DETAILS, null);
        held(REVIEW_REQUIRED);
        assertThat(assess(null).lines().getFirst().confirmedSubtotal()).isZero();
    }

    @Test
    void earlierUncorroboratedReviewBlocksLaterConfirmation() {
        add(1, "700");
        review(1, 1, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, null);
        reviews.set(0, new Review(1, reviews.getFirst().decision(), true, 30, null, false));
        review(1, 2, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, null);
        held(REVIEW_REQUIRED);
        assertThat(assess(null).documents().getFirst().effective()).isEmpty();
    }

    @Test
    void sourceIdentityCollisionRequiresExplicitRelationship() {
        add(1, "700");
        add(2, "800");
        var h = headers.getLast();
        headers.set(1, new Header(h.source(), date, h.recorded(), h.reference(), 1));
        held(REVIEW_REQUIRED);
        assertThat(assess(null).reasons()).contains(ReceiptAssessment.Reason.SOURCE_COLLISION);
    }

    @Test
    void contradictoryTargetsHaveNoEffectiveAffirmativeDecision() {
        add(1, "700");
        add(2, "700");
        add(3, "800", POSTED, 1L, null);
        review(2, 1, CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, 1L);
        review(3, 1, CONFIRMED_REPLACEMENT, CORRECTION_VERIFIED, 1L);
        held(REVIEW_REQUIRED);
        assertThat(assess(null).documents()).allSatisfy(d -> assertThat(d.effective()).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5"})
    void nonPositiveAcceptedQuantityIsInsufficient(String amount) {
        add(1, amount);
        held(ReceiptAssessment.Status.INSUFFICIENT_EVIDENCE);
    }

    @Test
    void holdDetachedReviewInsteadOfIgnoringIt() {
        add(1, "700");
        review(2, 1, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, 1L);
        assertThatThrownBy(() -> assess(null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void supplierSimulationMismatchInvalidatesSubtotal() {
        add(1, "700");
        var result = ReceiptEvaluator.assess(new ReceiptSnapshot(1, 2, true, false,
                items, headers, entries, reviews), null);
        assertThat(result.status()).isEqualTo(REVIEW_REQUIRED);
        assertThat(result.lines().getFirst().confirmedSubtotal()).isZero();
    }

    @Test
    void reversalReplacementExcludesBothDocuments() {
        add(1, "700");
        add(2, "700", REVERSED, 1L, null);
        review(2, 1, CONFIRMED_REPLACEMENT, CORRECTION_VERIFIED, 1L);
        quantity("0");
    }

    @Test
    void explicitlyDifferentLineLocatorsPreserveSeparateQuantities() {
        add(1, "700");
        entries.set(0, new Entry(1, 1, 1, 10, BigDecimal.ONE, GoodsReceiptLineStatus.POSTED, "L1"));
        entries.add(new Entry(2, 1, 1, 10, BigDecimal.ONE, GoodsReceiptLineStatus.POSTED, "L2"));
        quantity("2");
    }
}
