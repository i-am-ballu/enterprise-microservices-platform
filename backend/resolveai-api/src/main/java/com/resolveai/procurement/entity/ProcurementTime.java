package com.resolveai.procurement.entity;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

final class ProcurementTime {
    private ProcurementTime() {
    }

    static LocalDateTime utcMillis(OffsetDateTime source) {
        if (source == null || source.getNano() % 1_000_000 != 0) {
            throw new IllegalArgumentException("A timestamp with an explicit offset and exact milliseconds is required");
        }
        var instant = source.toInstant();
        if (instant.isBefore(LocalDateTime.of(1000, 1, 1, 0, 0).toInstant(ZoneOffset.UTC))
                || !instant.isBefore(LocalDateTime.of(10000, 1, 1, 0, 0).toInstant(ZoneOffset.UTC))) {
            throw new IllegalArgumentException("Timestamp outside MySQL DATETIME range");
        }
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
