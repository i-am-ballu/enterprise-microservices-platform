package com.resolveai.procurement.review;

interface WarehouseReviewRecorder {
    long recordMandatory(WarehouseReviewCommand command);
}
