package com.resolveai.procurement.review;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

import java.util.UUID;
import java.util.stream.Stream;

import static com.resolveai.procurement.review.WarehouseReviewOutcome.*;
import static com.resolveai.procurement.review.WarehouseReviewReason.*;
import static org.assertj.core.api.Assertions.*;

class WarehouseReceiptReviewTest {
    private final String request = UUID.randomUUID().toString();

    @ParameterizedTest
    @CsvSource({
            "CONFIRMED_RECEIPT,RECEIPT_VERIFIED,",
            "CONFIRMED_DUPLICATE,DUPLICATE_DOCUMENT,2",
            "CONFIRMED_REPLACEMENT,CORRECTION_VERIFIED,2",
            "REJECTED_CORRECTION,CORRECTION_REJECTED,2",
            "UNRESOLVED,CONFLICTING_RECEIPT_DETAILS,",
            "UNRESOLVED,AMBIGUOUS_RECEIPT_LINES,2",
            "INSUFFICIENT_EVIDENCE,MISSING_REQUIRED_EVIDENCE,"
    })
    void exactCatalog(WarehouseReviewOutcome outcome, WarehouseReviewReason reason, Long related) {
        var command = new WarehouseReviewCommand(1, related, null, 4, outcome, reason, request);
        var review = new WarehouseReceiptReview(command, 3, true);
        assertThat(review.revision()).isEqualTo(5);
        assertThat(review.matches(command, 3, true)).isTrue();
        assertThat(review.matches(command, 4, true)).isFalse();
        assertThat(review.matches(command, 3, false)).isFalse();
        for (var candidate : WarehouseReviewReason.values()) {
            if (candidate != reason && !(outcome == UNRESOLVED &&
                    (candidate == AMBIGUOUS_RECEIPT_LINES || candidate == CONFLICTING_RECEIPT_DETAILS))) {
                assertThatIllegalArgumentException().isThrownBy(() -> outcome.validate(candidate, related));
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"0,,,0","-1,,,0","1,0,,0","1,-1,,0","1,1,,0","1,,0,0","1,,-1,0","1,,,-1","1,,,2147483647"})
    void invalidScope(long id, Long related, Long evidence, int revision) {
        assertThatIllegalArgumentException().isThrownBy(() -> new WarehouseReviewCommand(id, related, evidence,
                revision, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, request));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"00000000-0000-0000-0000-000000000000","1-1-1-1-1",
            "01234567-ABCD-abcd-1234-0123456789ab","01234567-abcd-abcd-1234-0123456789ag"})
    void rejectsNonCanonicalRequest(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> new WarehouseReviewCommand(1, null, null,
                0, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, value));
    }

    @Test
    void rejectsWrongRelatedScopeAndActor() {
        assertThatIllegalArgumentException().isThrownBy(() -> CONFIRMED_RECEIPT.validate(RECEIPT_VERIFIED, 2L));
        assertThatIllegalArgumentException().isThrownBy(() -> CONFIRMED_DUPLICATE.validate(DUPLICATE_DOCUMENT, null));
        assertThatIllegalArgumentException().isThrownBy(() -> CONFIRMED_REPLACEMENT.validate(CORRECTION_VERIFIED, null));
        assertThatIllegalArgumentException().isThrownBy(() -> REJECTED_CORRECTION.validate(CORRECTION_REJECTED, null));
        var command = new WarehouseReviewCommand(1, null, null, 0, CONFIRMED_RECEIPT, RECEIPT_VERIFIED, request);
        assertThatIllegalArgumentException().isThrownBy(() -> new WarehouseReceiptReview(command, 0, true));
    }

    @ParameterizedTest
    @CsvSource({"-1,1","0,0","0,101","2147483647,2"})
    void invalidPage(int page, int size) {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new WarehouseReceiptReviewRepository().findHistoryByGrnId(1, page, size));
    }

    @Test
    void replayIncludesAllCommandFields() {
        var command = new WarehouseReviewCommand(1, 2L, null, 0, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, request);
        var review = new WarehouseReceiptReview(command, 5, true);
        Stream.of(new WarehouseReviewCommand(3, 2L, null, 0, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, request),
                new WarehouseReviewCommand(1, 3L, null, 0, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, request),
                new WarehouseReviewCommand(1, 2L, 4L, 0, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, request),
                new WarehouseReviewCommand(1, 2L, null, 1, UNRESOLVED, AMBIGUOUS_RECEIPT_LINES, request),
                new WarehouseReviewCommand(1, 2L, null, 0, UNRESOLVED, CONFLICTING_RECEIPT_DETAILS, request),
                new WarehouseReviewCommand(1, 2L, null, 0, CONFIRMED_DUPLICATE, DUPLICATE_DOCUMENT, request))
                .forEach(other -> assertThat(review.matches(other, 5, true)).isFalse());
    }
}
