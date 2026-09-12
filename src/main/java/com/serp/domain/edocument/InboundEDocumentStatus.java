package com.serp.domain.edocument;

/**
 * bkz. PROGRESS madde 156 - gelen e-Belge staging yaşam döngüsü.
 *
 * <pre>
 *   NEW             entegratörden çekildi, henüz tedarikçi/ürün eşlemesi yapılmadı (veya kısmi)
 *   MATCHED         tedarikçi VKN ile eşleşti; kalemlerin bir kısmı eşleşmemiş olabilir
 *   MATCH_CANDIDATE tedarikçi+tarih+tutara göre elle girilmiş bir taslak fatura adayı bulundu -
 *                   otomatik taslak ATLANDI, kullanıcı onayı bekliyor (madde 162 FAZ 6 "Mühürleme")
 *   AUTO_DRAFTED    tedarikçi + TÜM kalemler eşleşti → sistem otomatik TASLAK Alış Faturası oluşturdu
 *   SEALED          kullanıcı MATCH_CANDIDATE'i onayladı - taslak fatura GERÇEK e-Fatura verisiyle
 *                   üzerine yazıldı (aynı satır/id, madde 162 FAZ 6)
 *   IMPORTED        kullanıcı elle içe aktardı → PurchaseInvoice / (alış) DeliveryNote oluştu
 *   REJECTED        kullanıcı reddetti (entegratöre RED bildirimi gönderilebilir)
 *   IGNORED         kullanıcı "işleme alma" dedi (bize ait değil / mükerrer / alakasız)
 *   ERROR           ayrıştırma veya içe aktarma hatası (error_message dolu)
 * </pre>
 */
public enum InboundEDocumentStatus {
    NEW,
    MATCHED,
    MATCH_CANDIDATE,
    AUTO_DRAFTED,
    SEALED,
    IMPORTED,
    REJECTED,
    IGNORED,
    ERROR
}
