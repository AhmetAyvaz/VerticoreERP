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

    private static final String POS_ACCT_CONSUMER = "service.PosReceiptService (dinamik: \"POS_ACCT_\" + yontem)";

    static final List<ParameterDefinition> LIST = List.of(
        of("MEAL_TICKET_COMMISSION_EXPENSE_ACCOUNT", SALES, STRING, "653.02").title("Yemek Çeki Komisyon Gider Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE).desc("Yemek çeki firması komisyon gideri TDHP hesabı.")
            .consumedBy("service.MealTicketReconciliationService").build(),

        of("MEAL_TICKET_COMMISSION_VAT_ACCOUNT", SALES, STRING, "191.20").title("Yemek Çeki Komisyon KDV Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE).desc("Yemek çeki komisyonuna ait indirilecek KDV TDHP hesabı.")
            .consumedBy("service.MealTicketReconciliationService").build(),

        of("ORDER_ALLOWED_VAT_RATES", SALES, STRING, "0,1,10,20").title("Sipariş Geçerli KDV Oranları").unit("%")
            .regex(CatalogRegex.INT_CSV)
            .desc("Sipariş kalemlerinde kabul edilen KDV oranları (virgülle ayrık). Liste dışı oran girilirse kaydedilmez.")
            .consumedBy("service.OrderReferenceValidator").build(),

        of("POS_ACCT_NAKIT", SALES, STRING, "100.01").title("POS Nakit Hesabı").regex(CatalogRegex.ACCOUNT_CODE)
            .desc("POS nakit tahsilat TDHP hesabı.").consumedBy(POS_ACCT_CONSUMER).build(),
        of("POS_ACCT_KREDI_KARTI", SALES, STRING, "108.01").title("POS Kredi Kartı Hesabı").regex(CatalogRegex.ACCOUNT_CODE)
            .desc("POS kredi kartı slip TDHP hesabı.").consumedBy(POS_ACCT_CONSUMER).build(),
        of("POS_ACCT_YEMEK_CEKI", SALES, STRING, "108.02").title("POS Yemek Çeki Hesabı").regex(CatalogRegex.ACCOUNT_CODE)
            .desc("POS yemek çeki/kartı TDHP hesabı.").consumedBy(POS_ACCT_CONSUMER).build(),
        of("POS_ACCT_HEDIYE_CEKI", SALES, STRING, "108.03").title("POS Hediye Çeki Hesabı").regex(CatalogRegex.ACCOUNT_CODE)
            .desc("POS hediye çeki TDHP hesabı.").consumedBy(POS_ACCT_CONSUMER).build(),
        of("POS_ACCT_HAVALE", SALES, STRING, "102.01").title("POS Havale Hesabı").regex(CatalogRegex.ACCOUNT_CODE)
            .desc("POS havale/EFT tahsilat TDHP hesabı.").consumedBy(POS_ACCT_CONSUMER).build(),

        of("POS_ALLOW_PRICE_CHANGE", SALES, BOOLEAN, "false").title("Kasiyer Fiyat Değiştirebilir mi?")
            .desc("POS Terminali'nde kasiyer, sepete eklenen bir ürünün birim fiyatını manuel değiştirebilsin mi?")
            .consumedBy("service.PosReceiptService").build(),

        of("POS_AUTO_DAYEND_ENABLED", SALES, BOOLEAN, "true").title("Otomatik Gün Sonu İcmali")
            .desc("Her gece çalışan gün sonu icmali: faturalanmamış perakende fişler tek e-Arşiv faturasına konsolide edilir.")
            .consumedBy("service.PosDayEndScheduledJob").build(),

        of("POS_DEFAULT_CASH_ACCOUNT_ID", SALES, INTEGER, "1").title("POS Varsayılan Kasa Hesabı").min("1")
            .desc("POS satışlarının tahsilatının otomatik işleneceği varsayılan kasa hesabı kimliği.")
            .consumedBy("service.CashBankAccountResolverService").build(),

        of("POS_DEFAULT_CUSTOMER_ID", SALES, INTEGER, "").title("POS Varsayılan Cari").min("1")
            .desc("POS satışlarında müşteri seçilmediğinde kullanılacak varsayılan cari kartın kimliği.")
            .consumedBy("web.SalesInvoiceController", "service.PosDayEndService", "service.B2bSalesAnalysisService").build(),

        of("POS_ENABLED", SALES, BOOLEAN, "false").title("Hızlı Satış (POS) Aktif mi?")
            .desc("POS Terminali ve Sıcak Satış Kasa Fişleri menüleri kullanıma açılsın mı?")
            .consumedBy("web.PosShiftController", "service.PosReceiptService", "service.PresetWizardService").build(),

        of("POS_PRINT_AUTO", SALES, BOOLEAN, "false").title("Fiş Otomatik Yazdırılsın mı?")
            .desc("POS satışı tamamlandığında 80mm termal fiş otomatik yazdırma önizlemesine gitsin mi? (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("PRICING_ENGINE_DOCUMENT_ENFORCEMENT", SALES, BOOLEAN, "true").title("Fiyat Motoru Belge Zorlaması")
            .desc("Belge kaydında Pricing & Contract Engine devrede mi? true = cari anlaşma / fiyat listesi / minimum fiyat sunucuda zorlanır.")
            .consumedBy("service.pricing.DocumentPricingService").build(),

        of("SALES_CUST_BALANCE_DISPLAY_MODE", SALES, ENUM, "NET").enumOpts("NET,SEPARATE").title("Bakiye Gösterim Modu")
            .desc("Müşteri cari bakiyesi tek net rakam mı, borç/alacak ayrı mı gösterilsin? (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("SALES_CUST_DELETE_WITH_BALANCE_ACTION", SALES, ENUM, "WARN_AND_ALLOW").enumOpts("BLOCK,WARN_AND_ALLOW,ALLOW")
            .title("Bakiyeli Müşteri Silinmek İstendiğinde")
            .desc("Bakiyesi veya faturası olan bir müşteri silinmek istendiğinde davranış.")
            .consumedBy("web.CustomerController").build(),

        of("SALES_CUST_RISK_EXCEEDED_ACTION", SALES, ENUM, "ALLOW").enumOpts("ALLOW,WARN_AND_ALLOW,BLOCK")
            .title("Risk Limiti Aşıldığında")
            .desc("Müşterinin risk limiti aşıldığında sistem ne yapsın: izin ver, uyarıp izin ver, ya da engelle.")
            .consumedBy("service.SalesRuleValidationService").build(),

        of("SALES_DEFAULT_RETAIL_TCKN", SALES, STRING, "11111111111").title("Nihai Tüketici Varsayılan TCKN")
            .regex(CatalogRegex.ELEVEN_DIGITS)
            .desc("Perakende e-Arşiv faturalarında TCKN girilmediğinde kullanılacak 11 haneli varsayılan numara.")
            .consumedBy("service.B2bSalesAnalysisService").build(),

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

        of("SALES_INV_DEFAULT_CASH_ACCOUNT_ID", SALES, INTEGER, "1").title("Standart Peşin Satış Kasa Hesabı").min("1")
            .desc("Peşin satış faturalarının tahsilatının otomatik işleneceği varsayılan kasa/banka hesabı kimliği.")
            .consumedBy("service.CashBankAccountResolverService").build(),

        of("SALES_INV_DEFAULT_DUE_DAYS", SALES, INTEGER, "").title("Varsayılan Vade Süresi").unit("Gün").range("0", "365")
            .desc("Yeni bir vadeli satış faturası oluşturulurken önerilecek varsayılan ödeme vadesi.")
            .consumedBy("web.SalesInvoiceController").build(),

        of("SALES_INV_DEFAULT_PROFILE", SALES, STRING, "TEMEL_FATURA").title("Varsayılan Fatura Senaryosu")
            .desc("Sipariş/İrsaliye→Fatura dönüşümünde senaryo boşsa kullanılacak varsayılan (master_data_items INVOICE_PROFILE kodu).")
            .consumedBy("service.SalesOrderToInvoiceService").build(),

        of("SALES_INV_DEFAULT_TYPE", SALES, STRING, "SATIS").title("Varsayılan Fatura Tipi")
            .desc("Sipariş/İrsaliye→Fatura dönüşümünde tip boşsa kullanılacak varsayılan (master_data_items INVOICE_TYPE kodu).")
            .consumedBy("service.SalesOrderToInvoiceService").build(),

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

        of("SALES_OPEN_DELIVERY_NOTE_ENABLED", SALES, BOOLEAN, "true").title("Açık İrsaliye Aktif mi?")
            .desc("Faturasız (açık) irsaliye kesme akışı kullanıma açılsın mı?")
            .consumedBy("web.DeliveryNoteController", "service.MenuService", "service.PresetWizardService").build(),

        of("SALES_REP_PROFIT_CALCULATION_BASE", SALES, ENUM, "WEIGHTED_AVERAGE_COST")
            .enumOpts("FIFO_COST,WEIGHTED_AVERAGE_COST,LAST_PURCHASE_PRICE").title("Kârlılık Hesap Bazı")
            .desc("Satış raporlarında kâr/zarar hesaplanırken maliyet olarak hangi yöntem esas alınsın? (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("SALES_REP_SHOW_SALESMAN_PERFORMANCE", SALES, BOOLEAN, "false").title("Plasiyer Performansı Gösterilsin mi?")
            .desc("Satış raporlarında plasiyer bazlı performans karşılaştırması gösterilsin mi? (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("SALES_RETURN_DOCUMENT_MODE", SALES, ENUM, "CREDIT_NOTE").enumOpts("CREDIT_NOTE,NEGATIVE_INVOICE")
            .title("Satış İade Belge Modu")
            .desc("Satış iadeleri ayrı bir İade Faturası (Credit Note) mı, negatif tutarlı bir fatura mı? (Henüz iş mantığına bağlı değil - her zaman CreditNote.)")
            .consumedBy().build(),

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

        of("SALES_TX_DEFAULT_DATE_RANGE", SALES, ENUM, "TODAY").enumOpts("TODAY,THIS_WEEK,THIS_MONTH")
            .title("Varsayılan Tarih Aralığı")
            .desc("Satış Hareketleri ekranı ilk açıldığında hangi tarih aralığı ile filtrelensin? (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID", SALES, INTEGER, "1").title("Sıcak Satış Varsayılan Kasa Hesabı").min("1")
            .desc("Sıcak satış (doğrudan fatura) tahsilatının otomatik işleneceği varsayılan kasa hesabı kimliği.")
            .consumedBy("service.CashBankAccountResolverService").build(),

        of("SALES_VAN_SALES_DOCUMENT_TYPE", SALES, ENUM, "OPEN_DELIVERY_NOTE").enumOpts("OPEN_DELIVERY_NOTE,DIRECT_INVOICE")
            .title("Sıcak Satış Belge Tipi")
            .requires("OPEN_DELIVERY_NOTE", "SALES_OPEN_DELIVERY_NOTE_ENABLED", "true",
                "Sıcak satış belge tipi 'Açık irsaliye' seçildiğinde açık irsaliye akışı aktif olmalıdır (SALES_OPEN_DELIVERY_NOTE_ENABLED = true).")
            .desc("Sıcak satış tamamlandığında hangi belge türü kesilsin: açık irsaliye, ya da doğrudan fatura.")
            .consumedBy("service.VanSalesService").build(),

        of("SALES_VAN_SALES_ENABLED", SALES, BOOLEAN, "true").title("Sıcak Satış Aktif mi?")
            .desc("Araç üstü (sıcak) satış akışı kullanıma açılsın mı?")
            .consumedBy("service.PresetWizardService", "service.VanSalesService").build()
    );
}
