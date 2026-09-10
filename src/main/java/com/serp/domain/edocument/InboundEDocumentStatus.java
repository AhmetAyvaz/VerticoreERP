package com.serp.domain.edocument;

/**
 * bkz. PROGRESS madde 156 - gelen e-Belge staging yaşam döngüsü.
 *
 * <pre>
 *   NEW          entegratörden çekildi, henüz tedarikçi/ürün eşlemesi yapılmadı (veya kısmi)
 *   MATCHED      tedarikçi VKN ile eşleşti; kalemlerin bir kısmı eşleşmemiş olabilir
 *   AUTO_DRAFTED tedarikçi + TÜM kalemler eşleşti → sistem otomatik TASLAK Alış Faturası oluşturdu
 *   IMPORTED     kullanıcı elle içe aktardı → PurchaseInvoice / (alış) DeliveryNote oluştu
 *   REJECTED     kullanıcı reddetti (entegratöre RED bildirimi gönderilebilir)
 *   IGNORED      kullanıcı "işleme alma" dedi (bize ait değil / mükerrer / alakasız)
 *   ERROR        ayrıştırma veya içe aktarma hatası (error_message dolu)
 * </pre>
 */
public enum InboundEDocumentStatus {
    NEW,
    MATCHED,
    AUTO_DRAFTED,
    IMPORTED,
    REJECTED,
    IGNORED,
    ERROR
}
