package com.serp.domain.edocument;

/**
 * bkz. "Tüm e-Dönüşüm Modülleri" talimatı - polimorfik e-belge tipi. {@code e_document_integration_details}
 * + {@code EInvoiceIntegratorClient} yönlendirmesi bu enum üzerinden çalışır.
 */
public enum EDocumentType {
    SALES_INVOICE,
    PURCHASE_INVOICE,
    DESPATCH_ADVICE,   // e-İrsaliye
    E_SMM,             // e-Serbest Meslek Makbuzu
    E_MUSTAHSIL        // e-Müstahsil Makbuzu
}
