package com.resolveai.procurement.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

final class ProcurementMoney {
    private ProcurementMoney() {
    }

    static String currency(String value) {
        if (value == null) {
            return null;
        }
        // Validate before case conversion to reject Unicode characters that fold to ASCII.
        String code = value.strip();
        if (!code.matches("[A-Za-z]{3}")) {
            throw new IllegalArgumentException("Currency must contain three ASCII letters");
        }
        return code.toUpperCase(Locale.ROOT);
    }

    static BigDecimal amount(BigDecimal value, String currency) {
        return exact(value, currency, 4);
    }

    static BigDecimal unitPrice(BigDecimal value, String currency) {
        return exact(value, currency, 6);
    }

    private static BigDecimal exact(BigDecimal value, String currency, int scale) {
        if (value == null) {
            return null;
        }
        if (currency == null || value.signum() < 0) {
            throw new IllegalArgumentException("Monetary values must be nonnegative and have a currency");
        }
        if (value.signum() == 0) {
            return BigDecimal.ZERO.setScale(scale);
        }
        long integerDigits = (long) value.precision() - value.scale();
        if (integerDigits > 19 - scale || integerDigits < 1 - scale) {
            throw new IllegalArgumentException("Monetary value exceeds storage limits");
        }
        try {
            return value.setScale(scale, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Monetary value requires rounding", ex);
        }
    }
}
