package com.resolveai.procurement.entity;

import java.util.Locale;

final class MasterFields {
    private MasterFields() {
    }

    static String code(String value, String field, int limit) {
        return text(value == null ? null : value.toUpperCase(Locale.ROOT), field, limit);
    }

    static String text(String value, String field, int limit) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        String stripped = value.strip();
        if (stripped.codePointCount(0, stripped.length()) > limit) {
            throw new IllegalArgumentException(field + " exceeds " + limit + " characters");
        }
        return stripped;
    }
}
