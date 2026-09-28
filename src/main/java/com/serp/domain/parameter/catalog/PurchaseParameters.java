package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.BOOLEAN;
import static com.serp.domain.parameter.ParameterDataType.DECIMAL;
import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.PURCHASE;

import java.util.List;

/** bkz. test.md FP-01 - PURCHASE modülü parametre kataloğu. */
final class PurchaseParameters {

    private PurchaseParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("EDOC_INBOX_LOOKBACK_DAYS", PURCHASE, INTEGER, "30").title("Gelen Kutusu Geriye Dönük Tarama").unit("gün").range("1", "365")
            .desc("Gelen e-belge kutusu ilk taramada (başlangıç tarihi verilmediğinde) kaç gün geriye bakılacağı.")
            .consumedBy("service.einvoice.UyumsoftEInvoiceClient").build(),

        of("PURCH_DN_INVOICING_DEADLINE_DAYS", PURCHASE, INTEGER, "7").title("Gelen İrsaliye Takip Süresi").unit("Gün").range("0", "365")
            .desc("Açık bir gelen irsaliyenin faturasının beklendiği azami süre.")
            .consumedBy("events.webhook.ScheduledWebhookEvents").build(),

        of("PURCH_INV_AUTO_STOCK_ENTRY", PURCHASE, BOOLEAN, "true").title("Fatura Onayında Stok Artsın mı?")
            .desc("Alış faturası onaylandığında ürünlerin stok miktarı otomatik artırılsın mı?")
            .consumedBy("service.PurchaseInvoiceService").build(),

        of("PURCH_INV_CANCEL_POLICY", PURCHASE, ENUM, "REVERSAL_ENTRY").enumOpts("DRAFT_DELETE_ONLY,REVERSAL_ENTRY,BOTH_ALLOWED")
            .title("Alış Faturası İptal Politikası")
            .desc("Onaylanmış bir alış faturası iptal edilmek istendiğinde izlenecek yöntem.")
            .consumedBy("service.PurchaseInvoiceService").build(),

        of("PURCH_INV_DUPLICATE_DOC_NO_ACTION", PURCHASE, ENUM, "WARN").enumOpts("WARN,BLOCK").title("Yinelenen Belge No Aksiyonu")
            .desc("Aynı tedarikçiden daha önce kullanılmış bir belge numarasıyla fatura girilmek istendiğinde davranış.")
            .consumedBy("service.PurchaseInvoiceService").build(),

        of("PURCH_INV_UPDATE_PRODUCT_BUY_PRICE", PURCHASE, BOOLEAN, "true").title("Alış Fiyatı Otomatik Güncellensin mi?")
            .desc("Alış faturası onaylandığında birim fiyat ürün kartındaki güncel alış fiyatına yazılsın mı?")
            .consumedBy("service.PurchaseInvoiceService").build(),

        of("PURCH_MAX_STOCK_EXCEEDED_ACTION", PURCHASE, ENUM, "ALLOW").enumOpts("ALLOW,WARN,BLOCK")
            .title("Maks. Stok Aşımı Eylemi (Satın Alma)")
            .desc("Satın Alma Siparişi onayında öngörülen stok ürünün Maksimum Stok Seviyesini aşarsa uygulanacak eylem.")
            .consumedBy("service.PurchaseOrderService").build(),

        of("PURCH_OPEN_DELIVERY_NOTE_ENABLED", PURCHASE, BOOLEAN, "false").title("Açık İrsaliye Aktif mi? (Tedarikçi Yönü)")
            .desc("Gelen mal için faturasız (açık) irsaliye kaydı kullanıma açılsın mı?")
            .consumedBy("web.DeliveryNoteController", "service.MenuService").build(),

        of("PURCH_INV_APPROVER_MUST_DIFFER", PURCHASE, BOOLEAN, "false").title("Faturayı Giren Kişi Onaylayamasın")
            .desc("Açıksa alış faturasını oluşturan kullanıcı aynı faturayı onaylayamaz (görev ayrılığı).")
            .consumedBy("service.PurchaseInvoiceService").build(),

        of("PURCH_SUPP_DELETE_WITH_BALANCE_ACTION", PURCHASE, ENUM, "BLOCK").enumOpts("BLOCK,WARN_AND_ALLOW,ALLOW")
            .title("Bakiyeli Tedarikçi Silinmek İstendiğinde")
            .desc("Bakiyesi veya faturası olan bir tedarikçi silinmek istendiğinde davranış.")
            .consumedBy("web.SupplierController").build(),

        // bkz. PROGRESS madde 156 - gelen e-Belge (e-Fatura/e-Arşiv/e-İrsaliye) çekme motoru.
        of("EDOC_INBOX_POLL_CRON", PURCHASE, STRING, "0 0/30 * * * *").title("Gelen e-Belge Çekme Sıklığı (cron)")
            .desc("Entegratör gelen kutusunun otomatik çekilme sıklığı (Spring cron; boş = otomatik çekme kapalı).")
            .consumedBy("service.einvoice.inbound.InboundEDocumentScheduledJob").build(),

        of("EDOC_INBOX_AUTO_DRAFT", PURCHASE, BOOLEAN, "true").title("Tam Eşleşmede Otomatik Taslak Fatura")
            .desc("Tedarikçi (VKN) ve tüm kalemler (ürün) otomatik eşleştiğinde gelen e-Fatura'dan otomatik TASLAK Alış Faturası oluşturulsun mu?")
            .consumedBy("service.einvoice.inbound.InboundEDocumentService").build(),

        of("EDOC_INBOX_MARK_READ", PURCHASE, BOOLEAN, "false").title("Entegratörde Okundu İşaretle")
            .desc("Gelen belge çekilip ayrıştırıldıktan sonra entegratör gelen kutusunda 'alındı/işlendi' olarak işaretlensin mi?")
            .consumedBy("service.einvoice.inbound.InboundEDocumentService").build(),

        // bkz. PROGRESS madde 161 FAZ 8 - gelen e-Fatura, UBL OrderReference'daki sipariş
        // numarasıyla açık bir Satın Alma Siparişine eşleşirse, fatura tutarı sipariş tutarıyla
        // karşılaştırılır (yuvarlama/kur/küçük kargo farkları için tolerans).
        of("EDOC_INBOX_AMOUNT_TOLERANCE_ABS", PURCHASE, DECIMAL, "10").title("Tutar Toleransı (Mutlak)").unit("TL").min("0")
            .desc("Gelen e-Fatura tutarı, eşleştiği Satın Alma Siparişi tutarından bu kadar (TL) veya daha az "
                    + "sapıyorsa otomatik taslak engellenmez (yuvarlama/küçük kargo farkı). İki toleranstan (mutlak/yüzde) HANGİSİ daha "
                    + "gevşekse o uygulanır.")
            .consumedBy("service.einvoice.inbound.InboundEDocumentService").build(),

        of("EDOC_INBOX_AMOUNT_TOLERANCE_PCT", PURCHASE, DECIMAL, "1").title("Tutar Toleransı (Yüzde)").unit("%").range("0", "100")
            .desc("Gelen e-Fatura tutarı, eşleştiği Satın Alma Siparişi tutarından bu yüzdeden az sapıyorsa "
                    + "otomatik taslak engellenmez. Tolerans AŞILIRSA belge MATCHED'de kalır (otomatik taslak oluşmaz), "
                    + "kullanıcı manuel inceleyip içe aktarmalıdır.")
            .consumedBy("service.einvoice.inbound.InboundEDocumentService").build(),

        // bkz. PROGRESS madde 162 FAZ 6 - "Taslak Fatura Mühürleme": elle girilmiş bir taslak
        // faturanın gerçek e-Fatura'dan kaç gün ÖNCE girilmiş olabileceği makul pencere.
        of("EDOC_MANUAL_MATCH_DATE_WINDOW_DAYS", PURCHASE, INTEGER, "10").title("Taslak Eşleştirme Tarih Penceresi").unit("Gün").range("0", "90")
            .desc("Elle girilmiş bir taslak Satın Alma faturasının, gerçek e-Fatura'nın tarihinden en fazla kaç gün önce/sonra "
                    + "girilmiş olabileceği - bu pencere + tutar toleransı (EDOC_INBOX_AMOUNT_TOLERANCE_ABS/PCT) içindeki "
                    + "taslaklar 'Mühürleme' adayı olarak sunulur (asla otomatik/sessiz birleştirilmez).")
            .consumedBy("service.einvoice.inbound.InboundEDocumentService").build(),

        of("EDOC_INBOX_FIRST_RUN_DAYS", PURCHASE, INTEGER, "30").title("Gelen Kutusu İlk Çekim Geriye Dönüş").unit("gün").range("1", "365")
            .desc("Entegratörden gelen e-belge kutusu ilk kez çekilirken kaç gün geriye gidileceği.")
            .consumedBy("service.einvoice.inbound.InboundEDocumentService").advanced().build(),

        of("EDOC_INBOX_MAX_PER_POLL", PURCHASE, INTEGER, "60").title("Çekim Başına En Fazla Belge").range("1", "500")
            .desc("Her gelen e-belge çekiminde işlenecek en fazla belge sayısı (entegratör sınırlarına takılmamak için).")
            .consumedBy("service.einvoice.inbound.InboundEDocumentService").advanced().build()
    );
}
