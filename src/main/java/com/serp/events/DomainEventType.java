package com.serp.events;

/** bkz. serp-spec.md SS12 (Webhook Altyapisi) ve SS15 ek gorev 14/15. */
public enum DomainEventType {
    INVOICE_CREATED,
    STOCK_LOW,
    DELIVERY_NOTE_OVERDUE,
    CHECK_DUE_SOON,
    RETURN_APPROVED
}
