package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.BOOLEAN;
import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.SALES;

import java.util.List;

/** bkz. test.md FP-01 - SALES modülü parametre kataloğu (POS + fiyatlandırma dahil). */
final class SalesParameters {

    private SalesParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("STORE_ON_ACCOUNT_LIMIT_ACTION", SALES, ENUM, "BLOCK").enumOpts("BLOCK,REVIEW").title("Vitrin: Açık Hesap Limit Aşımında")
            .desc("Bayi vitrinde açık hesap (vadeli) sipariş verirken risk limitini aşarsa BLOCK = sipariş reddedilir, REVIEW = sipariş alınır ama onayınıza (Satış Siparişleri > Ödeme Bekleyenler) düşer. Risk hesabı Satış risk parametrelerini kullanır.")
            .consumedBy("service.StoreCheckoutService").build(),

        of("STORE_LOW_STOCK_THRESHOLD", SALES, INTEGER, "5").title("Vitrin: 'Az Kaldı' Stok Eşiği").unit("adet").range("1", "1000")
            .desc("Vitrinde stok bu miktarın altına inince ürün 'Az kaldı' olarak gösterilir (vitrin stok gösterimi 'Var/Yok/Az kaldı' seçiliyse).")
            .consumedBy("service.StoreCatalogService").build(),

        of("STORE_CHEQUE_DELIVERY_DAYS", SALES, INTEGER, "7").title("Vitrin: Çek/Senet Teslim Süresi").unit("gün").range("1", "90")
            .desc("Finans bayinin çek/senet bildirimini onayladıktan sonra fiziksel evrakın kaç gün içinde kuruma ulaşması beklenir? Süre dolunca aşağıdaki seçime göre uyarı verilir ya da sipariş iptal edilir.")
            .consumedBy("service.StoreChequeService").build(),

        of("STORE_CHEQUE_OVERDUE_ACTION", SALES, ENUM, "WARN").enumOpts("WARN,CANCEL").title("Vitrin: Çek/Senet Teslim Süresi Dolunca")
            .desc("Teslim süresi dolduğunda WARN = Finans'a uyarı bildirimi (sipariş durur), CANCEL = sipariş otomatik iptal edilir ve bayiye bildirilir.")
            .consumedBy("service.StoreChequeService").build(),

        of("STORE_CHEQUE_TERM_METHOD", SALES, ENUM, "WEIGHTED").enumOpts("WEIGHTED,SIMPLE").title("Vitrin: Çek/Senet Ortalama Vade Yöntemi")
            .desc("Bayi vitrinde birden çok çek/senet verdiğinde ortalama vade nasıl hesaplansın? WEIGHTED = tutarla ağırlıklı, SIMPLE = evrak sayısına göre basit ortalama. Carinin azami ortalama vadesiyle karşılaştırılır.")
            .consumedBy("service.StoreChequeIntake").build(),

        of("STORE_TRANSFER_HOLD_DAYS", SALES, INTEGER, "3").title("Vitrin: Havale Bekleme Süresi").unit("gün").range("1", "30")
            .desc("Vitrinde havale/EFT ile verilen siparişin ödemesi kaç gün beklensin? Bu sürede ürün miktarı vitrinde ayrılmış sayılır; süre dolunca sipariş otomatik iptal edilir ve müşteriye bildirilir.")
            .consumedBy("service.StoreTransferHoldService").build(),

        of("POS_ALLOW_PRICE_CHANGE", SALES, BOOLEAN, "false").title("Kasiyer Fiyat Değiştirebilir mi?")
            .desc("POS Terminali'nde kasiyer, sepete eklenen bir ürünün birim fiyatını manuel değiştirebilsin mi?")
            .consumedBy("service.PosReceiptService").build(),

        of("POS_AUTO_DAYEND_ENABLED", SALES, BOOLEAN, "true").title("Otomatik Gün Sonu İcmali")
            .desc("Her gece çalışan gün sonu icmali: faturalanmamış perakende fişler tek e-Arşiv faturasına konsolide edilir.")
            .consumedBy("service.PosDayEndScheduledJob").build(),

        of("POS_ENABLED", SALES, BOOLEAN, "false").title("Hızlı Satış (POS) Aktif mi?")
            .desc("POS Terminali ve Sıcak Satış Kasa Fişleri menüleri kullanıma açılsın mı?")
            .consumedBy("web.PosShiftController", "service.PosReceiptService").build(),

        of("PRICING_CAMPAIGN_DEFAULT_MONTHS", SALES, INTEGER, "1").title("Kampanya Varsayılan Süresi").unit("ay").range("1", "60")
            .desc("Bitiş tarihi girilmeyen kampanya, başlangıçtan itibaren bu kadar ay sürer.")
            .consumedBy("service.pricing.CampaignService").build(),

        of("POS_PRINT_AUTO", SALES, BOOLEAN, "false").title("Fiş Otomatik Yazdırılsın mı?")
            .desc("POS satışı tamamlandığında 80mm termal fiş otomatik yazdırma önizlemesine gitsin mi?")
            .consumedBy("web.pages.pos.PosTerminalPage (frontend - satış sonrası yazdırma)").build(),

        of("PRICING_ENGINE_DOCUMENT_ENFORCEMENT", SALES, BOOLEAN, "true").title("Fiyat Motoru Belge Zorlaması")
            .desc("Belge kaydında Pricing & Contract Engine devrede mi? true = cari anlaşma / fiyat listesi / minimum fiyat sunucuda zorlanır.")
            .consumedBy("service.pricing.DocumentPricingService").build(),

        of("SALES_CUST_DELETE_WITH_BALANCE_ACTION", SALES, ENUM, "BLOCK").enumOpts("BLOCK,WARN_AND_ALLOW,ALLOW")
            .title("Bakiyeli Müşteri Silinmek İstendiğinde")
            .desc("Bakiyesi veya faturası olan bir müşteri silinmek istendiğinde davranış.")
            .consumedBy("web.CustomerController").build(),

        of("SALES_INV_APPROVER_MUST_DIFFER", SALES, BOOLEAN, "false").title("Faturayı Giren Kişi Onaylayamasın")
            .desc("Açıksa satış faturasını oluşturan kullanıcı aynı faturayı onaylayamaz (görev ayrılığı).")
            .consumedBy("service.SalesInvoiceService").build(),

        of("SALES_CUST_RISK_EXCEEDED_ACTION", SALES, ENUM, "WARN_AND_ALLOW").enumOpts("ALLOW,WARN_AND_ALLOW,BLOCK")
            .title("Risk Limiti Aşıldığında")
            .desc("Müşterinin risk limiti aşıldığında sistem ne yapsın: izin ver, uyarıp izin ver, ya da engelle.")
            .consumedBy("service.SalesRuleValidationService").build(),

        of("SALES_DN_DEADLINE_ACTION", SALES, ENUM, "WARN").enumOpts("WARN,BLOCK_NEW_DN").title("İrsaliye Süre Aşımı Aksiyonu")
            .desc("Faturalandırma süresi geçen açık irsaliyeler için: yalnızca uyarı, ya da yeni açık irsaliye oluşturmayı engelle.")
            .consumedBy("service.SalesRuleValidationService").build(),

        of("SALES_DN_INVOICING_DEADLINE_DAYS", SALES, INTEGER, "7").title("İrsaliye Faturalandırma Süresi").unit("Gün").range("0", "365")
            .desc("Açık bir irsaliyenin faturaya dönüştürülmesi gereken azami süre.")
            .consumedBy("events.webhook.ScheduledWebhookEvents", "service.SalesRuleValidationService").build(),

        of("SALES_INV_CANCEL_POLICY", SALES, ENUM, "REVERSAL_ENTRY").enumOpts("DRAFT_DELETE_ONLY,REVERSAL_ENTRY,BOTH_ALLOWED")
            .title("Satış Faturası İptal Politikası")
            .desc("Onaylanmış bir satış faturası iptal edilmek istendiğinde: sadece taslak silinebilir, ters kayıt (storno) atılır, ya da ikisi.")
            .consumedBy("service.SalesInvoiceService").build(),

        of("SALES_INV_OVERDUE_POLICY", SALES, ENUM, "ALLOW").enumOpts("ALLOW,REQUIRE_PIN,BLOCK").title("Vade Aşımı Politikası")
            .desc("Vadesi geçmiş bakiyesi olan bir müşteriye yeni fatura kesilmek istendiğinde: izin ver, PIN/onay iste, ya da engelle.")
            .consumedBy("service.SalesRuleValidationService").build(),

        of("SALES_INV_STOCK_DEDUCT_MOMENT", SALES, ENUM, "ON_APPROVE").enumOpts("ON_SAVE,ON_APPROVE,ON_DELIVERY_NOTE")
            .title("Stok Düşme Anı")
            .desc("Satış faturasındaki ürünlerin stoktan ne zaman düşüleceği: kayıt anında, onay anında, ya da irsaliye kesildiğinde.")
            .consumedBy("service.SalesInvoiceService")
            .requires("ON_DELIVERY_NOTE", "SALES_OPEN_DELIVERY_NOTE_ENABLED", "true",
                "Stok düşme anı 'İrsaliye kesildiğinde' seçildiğinde açık irsaliye akışı aktif olmalıdır (SALES_OPEN_DELIVERY_NOTE_ENABLED = true).")
            .build(),

        of("SALES_OPEN_DELIVERY_NOTE_ENABLED", SALES, BOOLEAN, "false").title("Açık İrsaliye Aktif mi?")
            .desc("Faturasız (açık) irsaliye kesme akışı kullanıma açılsın mı?")
            .consumedBy("web.DeliveryNoteController", "service.MenuService").build(),

        // bkz. PROGRESS madde 158 F7 (spec §3 S10)
        of("CAMPAIGN_RETURN_GIFT_CLAWBACK", SALES, BOOLEAN, "false")
            .title("İadede Kampanya Hediyesi Otomatik Ücretlendirilsin mi?")
            .desc("Kısmi iade bir BUY_X_GET_Y kampanyasının alım eşiğinin altına düşürüyorsa, "
                + "hediye ürünün güncel satış değeri otomatik olarak cariye borç yazılsın mı? "
                + "false = yalnızca Fiyat İz Kayıtları'na uyarı düşülür (varsayılan, güvenli).")
            .consumedBy("service.ReturnService").build(),

        of("SALES_RISK_INCLUDE_OPEN_ORDERS", SALES, BOOLEAN, "false").title("Risk Kontrolüne Açık Siparişleri Dahil Et")
            .desc("Müşteri risk limiti kontrolünde açık (onaylı, karşılanmamış) siparişlerin tutarı da projeksiyona eklensin mi?")
            .consumedBy("service.SalesRuleValidationService").build(),

        // bkz. Faz S / S1g - çek/senet bayi bildirimi sonrası portföy riski
        of("SALES_RISK_INCLUDE_PORTFOLIO_CHECKS", SALES, BOOLEAN, "false").title("Risk Kontrolüne Portföydeki Çek/Senetleri Dahil Et")
            .desc("Müşteriden alınan ve henüz tahsil edilmemiş çek/senetler (portföyde, tahsilde, teminatta) cari risk "
                + "projeksiyonuna eklensin mi? Çek/senet alındığında cari bakiye düştüğü için, tahsil edilene kadar "
                + "gerçek risk bakiyeden düşüktür. Dövizli evrakta defter kuruyla TL karşılığı alınır.")
            .consumedBy("service.SalesRuleValidationService").build(),

        of("SALES_VAN_SALES_DOCUMENT_TYPE", SALES, ENUM, "OPEN_DELIVERY_NOTE").enumOpts("OPEN_DELIVERY_NOTE,DIRECT_INVOICE")
            .title("Sıcak Satış Belge Tipi")
            .requires("OPEN_DELIVERY_NOTE", "SALES_OPEN_DELIVERY_NOTE_ENABLED", "true",
                "Sıcak satış belge tipi 'Açık irsaliye' seçildiğinde açık irsaliye akışı aktif olmalıdır (SALES_OPEN_DELIVERY_NOTE_ENABLED = true).")
            .desc("Sıcak satış tamamlandığında hangi belge türü kesilsin: açık irsaliye, ya da doğrudan fatura.")
            .consumedBy("service.VanSalesService").build(),

        of("SALES_VAN_SALES_ENABLED", SALES, BOOLEAN, "false").title("Sıcak Satış Aktif mi?")
            .desc("Araç üstü (sıcak) satış akışı kullanıma açılsın mı?")
            .consumedBy("service.VanSalesService").build(),

        of("SALES_OFFER_EXPIRED_CONVERT_POLICY", SALES, ENUM, "BLOCK").enumOpts("BLOCK,ALLOW").title("Süresi Geçmiş Teklif Siparişe Dönüşsün mü?")
            .desc("Geçerlilik tarihi geçmiş satış teklifinin siparişe dönüştürülmesi: BLOCK = engelle (teklifi revize edin), ALLOW = izin ver.")
            .consumedBy("service.OfferOrderLinkService", "service.SalesOfferToOrderService").build(),

        of("PRICING_PRICE_SCALE", SALES, INTEGER, "2").title("Fiyat Yuvarlama Hane Sayısı").range("0", "6")
            .desc("Fiyat motorunun hesapladığı birim fiyatların yuvarlanacağı ondalık hane sayısı.")
            .consumedBy("service.pricing.PricingEngine").advanced().build(),

        of("PRICING_ROUND_MODE", SALES, ENUM, "HALF_UP").enumOpts("HALF_UP,HALF_EVEN,HALF_DOWN,UP,DOWN,CEILING,FLOOR").title("Fiyat Yuvarlama Yöntemi")
            .desc("Fiyat motoru birim fiyat yuvarlama yöntemi (Java RoundingMode): HALF_UP = 0,5 ve üstü yukarı.")
            .consumedBy("service.pricing.PricingEngine").advanced().build(),

        of("SALES_INV_JOURNAL_MOMENT", SALES, ENUM, "ON_APPROVE").enumOpts("ON_APPROVE,ON_CONFIRM").title("Satış Faturası Yevmiye Anı")
            .desc("Yevmiye fişinin kesildiği an: ON_APPROVE = fatura onayında (yardımcı defter = büyük defter), ON_CONFIRM = GİB onayında. e-Arşiv/kağıt faturada her koşulda onay anında kesilir.")
            .consumedBy("service.SalesInvoiceService").build(),

        of("SALES_INV_MAX_BACKDATE_DAYS", SALES, INTEGER, "7").title("Satış Faturası Geriye Dönük Tarih Sınırı").unit("gün").range("0", "3650")
            .desc("Satış faturası formunda seçilebilecek en eski tarih (bugünden kaç gün geriye). Yasal e-Fatura/e-Arşiv düzenleme süresi 7 gündür; başka bir yazılımdan geçen (devir) şirketler geçmiş dönem kayıtlarını girmek için geçici olarak artırabilir.")
            .consumedBy("web.SalesInvoiceController").build()
    );
}
