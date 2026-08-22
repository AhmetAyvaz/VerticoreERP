package com.serp.domain.accounting;

public enum PostingEventType {
    SALES_INVOICE_APPROVED,
    PURCHASE_INVOICE_APPROVED,
    SALES_RETURN_APPROVED,
    PURCHASE_RETURN_APPROVED,
    SALES_INVOICE_CANCELLED,
    PURCHASE_INVOICE_CANCELLED,
    /** bkz. {@link com.serp.service.FiscalYearClosingService} - Fiscal Year kapanışında
     * üretilen KAPANIS fişinin `source_event`i; `source_document_id` o Mali Yıl'ın id'sidir -
     * bu ikisi birlikte "bu Mali Yıl için zaten bir kapanış fişi üretildi mi" sorusunu
     * idempotent şekilde yanıtlamak için kullanılır (bkz. o servisin javadoc'u). */
    FISCAL_YEAR_CLOSED
}
