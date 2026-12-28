package com.resolveai.procurement.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import static com.resolveai.procurement.entity.SupplierConfirmationType.DELIVERY_CLAIM;
import static com.resolveai.procurement.entity.SupplierConfirmationType.DELIVERY_COMMITMENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class SupplierConfirmationTest {

    private final Supplier supplier = new Supplier("S", "Supplier", true, true);
    private final PurchaseOrder order = new PurchaseOrder("PO", supplier, 1L, LocalDate.of(2026, 1, 1), true);
    private final PurchaseOrderLine line = new PurchaseOrderLine(order, 1,
            new Product("P", "Part", "PCS", true, true), new BigDecimal("1000"));
    private final OffsetDateTime promise = OffsetDateTime.parse("2020-01-01T01:00:00.123+02:00");

    private SupplierConfirmation claim(BigDecimal quantity) {
        return new SupplierConfirmation(line, " Doc-É ", 1, DELIVERY_CLAIM, quantity, null, true, " File-A ", null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.0001", "1000.00000", "1200", "999999999999999.9999"})
    void preservesClaimsIncludingZeroAndOverConfirmation(String value) {
        var evidence = claim(new BigDecimal(value));
        assertThat(evidence.getConfirmedQuantity()).isEqualByComparingTo(value).hasScaleOf(4);
        assertThat(evidence.getSupplier()).isSameAs(supplier);
        assertThat(evidence.getPurchaseOrder()).isSameAs(order);
        assertThat(evidence.getPurchaseOrderLine().getUnitOfMeasure()).isEqualTo("PCS");
        assertThat(evidence.getSupplierReference()).isEqualTo("Doc-É");
        assertThat(evidence.getSourceReference()).isEqualTo("File-A");
        assertThat(evidence.getPromisedAt()).isNull();
        assertThat(evidence.getRecordedAt()).isNull();
        assertThat(evidence.getSupersedes()).isNull();
        assertThat(line.getOrderedQuantity()).isEqualByComparingTo("1000");
        assertThat(order.getStatus()).isEqualTo(PurchaseOrderStatus.OPEN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.00001", "0.00001", "1000000000000000"})
    void rejectsInvalidQuantitiesForBothTypes(String value) {
        for (var type : SupplierConfirmationType.values()) {
            assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                    line, "Doc", 1, type, new BigDecimal(value), promise, true, "Source", null));
        }
    }

    @Test
    void commitmentRequiresPositiveQuantityAndPromise() {
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc", 1, DELIVERY_COMMITMENT, BigDecimal.ZERO, promise, true, "Source", null));
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc", 1, DELIVERY_COMMITMENT, BigDecimal.ONE, null, true, "Source", null));
    }

    @Test
    void acceptsHistoricalPromiseAndNormalizesToUtcWithoutRounding() {
        for (var type : SupplierConfirmationType.values()) {
            var statement = new SupplierConfirmation(line, "Doc", 1, type, BigDecimal.ONE, promise, true, "Source", null);
            assertThat(statement.getPromisedAt()).isEqualTo(LocalDateTime.parse("2019-12-31T23:00:00.123"));
            assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                    line, "Doc", 1, type, BigDecimal.ONE, promise.plusNanos(1), true, "Source", null));
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "\t"})
    void requiresBothExternalReferences(String invalid) {
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, invalid, 1, DELIVERY_CLAIM, BigDecimal.ONE, null, true, "Source", null));
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc", 1, DELIVERY_CLAIM, BigDecimal.ONE, null, true, invalid, null));
    }

    @Test
    void rejectsInvalidOrMissingStatementFields() {
        assertThatIllegalArgumentException().isThrownBy(() -> claim(null));
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                null, "Doc", 1, DELIVERY_CLAIM, BigDecimal.ONE, null, true, "Source", null));
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc", 0, DELIVERY_CLAIM, BigDecimal.ONE, null, true, "Source", null));
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc", 1, null, BigDecimal.ONE, null, true, "Source", null));
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc", 1, DELIVERY_CLAIM, BigDecimal.ONE, null, false, "Source", null));
    }

    @Test
    void requiresPersistedPredecessor() {
        var original = claim(BigDecimal.ONE);
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc-É", 2, DELIVERY_CLAIM, BigDecimal.ZERO, null, true, "Source", original));
    }

    @Test
    void correctionRequiresExactReferenceTypeAndIncreasingRevision() {
        setField(supplier, "supplierId", 1L);
        setField(order, "purchaseOrderId", 2L);
        setField(line, "poLineId", 3L);
        var prior = new SupplierConfirmation(line, "Doc", 2, DELIVERY_CLAIM, BigDecimal.ONE, null, true, "Source", null);
        setField(prior, "confirmationId", 4L);
        var valid = new SupplierConfirmation(line, "Doc", 3, DELIVERY_CLAIM, BigDecimal.ZERO, null, true, "Source", prior);
        assertThat(valid.getSupersedes()).isSameAs(prior);
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "doc", 3, DELIVERY_CLAIM, BigDecimal.ONE, null, true, "Source", prior));
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc", 3, DELIVERY_COMMITMENT, BigDecimal.ONE, promise, true, "Source", prior));
        assertThatIllegalArgumentException().isThrownBy(() -> new SupplierConfirmation(
                line, "Doc", 2, DELIVERY_CLAIM, BigDecimal.ONE, null, true, "Source", prior));
    }
}
