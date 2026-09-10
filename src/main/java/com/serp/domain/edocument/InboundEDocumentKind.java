package com.serp.domain.edocument;

/**
 * bkz. PROGRESS madde 156 - gelen e-Belge türü. e-Fatura ve e-Arşiv (alıcı olarak gelen) tek
 * {@code INVOICE} altında toplanır (ikisi de UBL Invoice, aynı ayrıştırıcı); e-İrsaliye ayrı
 * ({@code DespatchAdvice} UBL şeması).
 */
public enum InboundEDocumentKind {
    INVOICE,
    DESPATCH
}
