package com.resolveai.procurement.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class ProcurementQuantity {
    private ProcurementQuantity() {
    }

    static BigDecimal nonNegative(BigDecimal value) {
        return value != null && value.signum() == 0 ? BigDecimal.ZERO.setScale(4) : positive(value);
    }

    static BigDecimal positive(BigDecimal value) {
        if (value == null || value.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        // Bound the exponent before rescaling, including scientific notation.
        long integerDigits = (long) value.precision() - value.scale();
        if (integerDigits > 15 || integerDigits < -3) {
            throw new IllegalArgumentException("Quantity is outside DECIMAL(19,4)");
        }
        try {
            return value.setScale(4, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Quantity requires rounding", ex);
        }
    }
}
