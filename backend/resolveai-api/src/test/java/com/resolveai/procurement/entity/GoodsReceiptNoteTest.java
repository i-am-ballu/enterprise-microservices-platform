package com.resolveai.procurement.entity;

import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Modifier;
import java.time.LocalDate;
import java.util.Arrays;

import static com.resolveai.procurement.entity.GoodsReceiptDocumentStatus.ACCEPTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class GoodsReceiptNoteTest {

    private final LocalDate date = LocalDate.of(2026, 1, 15);
    private final Supplier supplier = new Supplier("S", "Supplier", true, true);
    private final PurchaseOrder order = new PurchaseOrder("PO", supplier, 1L, date, true);

    private GoodsReceiptNote note(String number, int revision, GoodsReceiptNote prior, GoodsReceiptNote canonical) {
        return new GoodsReceiptNote(order, number, revision, date, ACCEPTED, true, " Ref/A ", 1L, prior, canonical);
    }

    private GoodsReceiptNote existing() {
        setField(supplier, "supplierId", 1L);
        setField(order, "purchaseOrderId", 2L);
        var original = note("Grn 01", 2, null, null);
        setField(original, "grnId", 3L);
        return original;
    }

    @ParameterizedTest
    @EnumSource(GoodsReceiptDocumentStatus.class)
    void retainsSourceDetailsEvenWithInactiveSupplier(GoodsReceiptDocumentStatus status) {
        supplier.deactivate();
        var receipt = new GoodsReceiptNote(order, "  Grn / 01  ", 1, date, status, true, " Ref/A ", 1L, null, null);
        assertThat(receipt.getSupplier()).isSameAs(supplier);
        assertThat(receipt.getSourceGrnNumber()).isEqualTo("Grn / 01");
        assertThat(receipt.getSourceReference()).isEqualTo("Ref/A");
        assertThat(receipt.getDocumentStatus()).isEqualTo(status);
        assertThat(receipt.getRecordedAt()).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void requiresSourceIdentityAndLocator(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> note(value, 1, null, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new GoodsReceiptNote(order, "A", 1, date, ACCEPTED, true, value, 1L, null, null));
    }

    @Test
    void requiresOrderDateStatusActorAndMatchingSimulation() {
        assertThatIllegalArgumentException().isThrownBy(() -> note("A", 0, null, null));
        assertThatIllegalArgumentException().isThrownBy(() -> note("A".repeat(101), 1, null, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new GoodsReceiptNote(null, "A", 1, date, ACCEPTED, true, "R", 1L, null, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new GoodsReceiptNote(order, "A", 1, null, ACCEPTED, true, "R", 1L, null, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new GoodsReceiptNote(order, "A", 1, date, null, true, "R", 1L, null, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new GoodsReceiptNote(order, "A", 1, date, ACCEPTED, false, "R", 1L, null, null));
        for (Long actor : new Long[]{null, 0L, -1L}) {
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new GoodsReceiptNote(order, "A", 1, date, ACCEPTED, true, "R", actor, null, null));
        }
    }

    @Test
    void requiresHigherRevisionOnlyWhenReusingTheNumber() {
        var prior = existing();
        assertThat(note("Grn 01", 3, prior, null).getSupersedes()).isSameAs(prior);
        assertThat(note("Replacement", 1, prior, null).getSupersedes()).isSameAs(prior);
        assertThat(note("Grn 01", 3, null, null).getSupersedes()).isNull();
        assertThatIllegalArgumentException().isThrownBy(() -> note("Grn 01", 1, prior, null));
        assertThatIllegalArgumentException().isThrownBy(() -> note(" Grn 01 ", 2, prior, null));
        assertThatIllegalArgumentException().isThrownBy(() -> note("Grn 01", 2, null, prior));
        assertThat(prior.getDocumentRevision()).isEqualTo(2);
        assertThat(prior.getSupersedes()).isNull();
    }

    @Test
    void rejectsUnsavedTargetsAndAmbiguousOrChainedLinks() {
        var unsaved = note("A", 1, null, null);
        assertThatIllegalArgumentException().isThrownBy(() -> note("B", 1, unsaved, null));
        assertThatIllegalArgumentException().isThrownBy(() -> note("B", 1, null, unsaved));
        var prior = existing();
        assertThatIllegalArgumentException().isThrownBy(() -> note("B", 1, prior, prior));
        var duplicate = note("B", 1, null, prior);
        setField(duplicate, "grnId", 4L);
        assertThatIllegalArgumentException().isThrownBy(() -> note("C", 1, duplicate, null));
        assertThatIllegalArgumentException().isThrownBy(() -> note("C", 1, null, duplicate));
    }

    @Test
    void rejectsZeroIdForBothKindsOfLink() {
        var invalid = existing();
        setField(invalid, "grnId", 0L);
        assertThatIllegalArgumentException().isThrownBy(() -> note("B", 1, invalid, null));
        assertThatIllegalArgumentException().isThrownBy(() -> note("B", 1, null, invalid));
    }

    @Test
    void rejectsLinksAcrossOrdersOrSuppliers() {
        var prior = existing();
        var other = new Supplier("T", "Other", true, true);
        setField(other, "supplierId", 5L);
        for (var source : new Supplier[]{supplier, other}) {
            var another = new PurchaseOrder("PO2", source, 1L, date, true);
            setField(another, "purchaseOrderId", 6L);
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new GoodsReceiptNote(another, "A", 1, date, ACCEPTED, true, "R", 1L, prior, null));
            assertThatIllegalArgumentException().isThrownBy(() ->
                    new GoodsReceiptNote(another, "A", 1, date, ACCEPTED, true, "R", 1L, null, prior));
        }
    }

    @Test
    void rejectedAttemptLeavesPriorEvidenceAvailableForAnExplicitReplacement() {
        var prior = existing();
        assertThatIllegalArgumentException().isThrownBy(() -> new GoodsReceiptNote(order, "Grn 01", 3, date,
                GoodsReceiptDocumentStatus.REJECTED, true, "Attempt", 1L, prior, null));
        assertThat(prior.getDocumentStatus()).isEqualTo(ACCEPTED);
        for (var status : new GoodsReceiptDocumentStatus[]{
                GoodsReceiptDocumentStatus.CANCELLED, GoodsReceiptDocumentStatus.REVERSED}) {
            var source = new GoodsReceiptNote(order, "Grn 01", 3, date, status, true, "Source", 1L, prior, null);
            assertThat(source.getSupersedes()).isSameAs(prior);
        }
    }

    @Test
    void evidenceExposesOnlyReadAccess() {
        for (var type : new Class<?>[]{GoodsReceiptNote.class, GoodsReceiptLine.class}) {
            assertThat(type.isAnnotationPresent(Immutable.class)).isTrue();
            assertThat(Arrays.stream(type.getDeclaredMethods()).filter(m -> Modifier.isPublic(m.getModifiers())))
                    .allMatch(m -> m.getParameterCount() == 0 && m.getReturnType() != void.class);
        }
    }
}
