package com.resolveai.procurement.review;

import com.resolveai.procurement.entity.GoodsReceiptLineStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

record ReceiptSnapshot(long order, long supplier, boolean simulated, boolean supplierSimulated,
                       List<Item> items, List<Header> headers, List<Entry> entries, List<Review> reviews) {
    record Item(long id, long product, String unit, BigDecimal ordered, boolean simulated) {}
    record Header(GoodsReceiptNoteView source, LocalDate date, LocalDateTime recorded, String reference,
                  long numberGroup) {}
    record Entry(long id, long grn, long order, long item, BigDecimal quantity, GoodsReceiptLineStatus status,
                 String locator) {}
    record Review(long grn, ReceiptAssessment.Decision decision, boolean simulated, long actor,
                  Long evidence, boolean corroborated) {}
}
