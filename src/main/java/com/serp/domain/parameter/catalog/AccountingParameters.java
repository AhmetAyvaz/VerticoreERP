package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.BOOLEAN;
import static com.serp.domain.parameter.ParameterDataType.DECIMAL;
import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.ACCOUNTING;

import java.util.List;

/** bkz. test.md FP-01 - ACCOUNTING modülü parametre kataloğu. */
final class AccountingParameters {

    private AccountingParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("ACCOUNTING_SALES_DISCOUNT_ACCOUNT", ACCOUNTING, STRING, "611.01")
            .title("Satış İskonto Hesabı").regex(CatalogRegex.ACCOUNT_CODE)
            .desc("Satış faturası otomatik yevmiye fişinde iskontonun yazılacağı TDHP hesabı.")
            .consumedBy("service.pricing.PricingAccountingBridge").build(),

        of("ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY", ACCOUNTING, BOOLEAN, "false")
            .title("Ana Hesaba Doğrudan Fiş Girişi")
            .desc("Grup/Sınıf/Ana Hesap (alt hesap olmayan) kodlarına doğrudan yevmiye satırı yazılabilsin mi?")
            .consumedBy("web.JournalEntryController").build(),

        of("ACCT_ALLOW_UNBALANCED_JOURNAL", ACCOUNTING, BOOLEAN, "false")
            .title("Dengesiz Fişe İzin Ver")
            .desc("Borç ve alacak toplamı eşit olmayan bir yevmiye fişinin kaydedilmesine izin verilsin mi?")
            .consumedBy("web.JournalEntryController").build(),

        of("ACCT_ALLOW_ZERO_AMOUNT_JOURNAL", ACCOUNTING, BOOLEAN, "true")
            .title("Sıfır Tutarlı Yevmiye Fişi")
            .desc("Tüm satırları 0 tutarlı (ör. %100 iskontolu fatura) bir otomatik yevmiye fişi üretilsin mi?")
            .consumedBy("service.JournalPostingService").build(),

        of("ACCT_AUTO_PROFIT_LOSS_TRANSFER", ACCOUNTING, BOOLEAN, "true")
            .title("Otomatik Kâr/Zarar Aktarımı")
            .desc("Kapanış fişi yokken Bilanço özkaynaklarında dönem net kâr/zararı Gelir Tablosu'ndan dinamik hesaplanıp gösterilsin mi?")
            .consumedBy("web.AccountingReportController").build(),

        of("ACCT_CASH_TEVSIK_LIMIT", ACCOUNTING, DECIMAL, "7000").title("Nakit Tevsik Sınırı").unit("TL").min("0")
            .desc("Nakit tevsik (belgelendirme) zorunluluğu sınırı (TL) - bu tutarı aşan nakit tahsilatta Mahsup (Banka) fişi önerilir.")
            .consumedBy("web.PaymentController").build(),

        of("ACCT_CASH_TEVSIK_POLICY", ACCOUNTING, ENUM, "WARN_AND_ALLOW").enumOpts("WARN_AND_ALLOW,BLOCK")
            .title("Nakit Tevsik Politikası")
            .desc("VUK 459: tevsik sınırı üzeri nakit tahsilat/ödemede davranış. WARN_AND_ALLOW: uyar ama kaydet. BLOCK: engelle.")
            .consumedBy("web.PaymentController").build(),

        of("ACCT_CORPORATE_TAX_RATE", ACCOUNTING, DECIMAL, "25").title("Kurumlar Vergisi Oranı").unit("%").range("0", "100")
            .desc("Kurumlar vergisi oranı % - dönem sonu 691 (Vergi Karşılığı) tahakkukunda kullanılır. (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("ACCT_LOCK_DATE", ACCOUNTING, STRING, "").title("Muhasebe Kilit Tarihi").regex(CatalogRegex.DATE_OR_EMPTY)
            .desc("Bu tarihte veya öncesinde tarihli yevmiye fişi girilemez/değiştirilemez/iptal edilemez. Boş = kilit yok.")
            .consumedBy("service.AccountingPeriodLockService", "service.edefter.EdefterPeriodService").build(),

        of("ACCT_SUB_ACCOUNT_LENGTH_RULE", ACCOUNTING, STRING, "3.2.2").title("Alt Hesap Kod Formatı")
            .desc("TDHP'de Grup.Sınıf.Ana Hesap.Alt Hesap basamak uzunluklarını tanımlayan format. (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("ASSET_DISPOSAL_DEFAULT_COLLECTION_ACCOUNT", ACCOUNTING, STRING, "100.01")
            .title("Elden Çıkarma Varsayılan Tahsilat Hesabı").regex(CatalogRegex.ACCOUNT_CODE)
            .desc("Duran varlık elden çıkarmada tahsil hesabı belirtilmezse kullanılan varsayılan (nakit).")
            .consumedBy("service.DepreciationService").build(),

        of("ASSET_DISPOSAL_GAIN_ACCOUNT", ACCOUNTING, STRING, "679.03").title("Sabit Kıymet Satış Kârı Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE).desc("Duran varlık satış kârı TDHP hesabı.")
            .consumedBy("service.DepreciationService").build(),

        of("ASSET_DISPOSAL_LOSS_ACCOUNT", ACCOUNTING, STRING, "689.03").title("Sabit Kıymet Satış Zararı Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE).desc("Duran varlık satış zararı TDHP hesabı.")
            .consumedBy("service.DepreciationService").build(),

        of("ASSET_REVALUATION_FUND_ACCOUNT", ACCOUNTING, STRING, "522.01").title("Yeniden Değerleme Fonu Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE).desc("VUK Mük.298 yeniden değerleme artışları (özkaynak) TDHP hesabı.")
            .consumedBy("service.DepreciationService").build(),

        of("FX_DIFF_INVOICE_ENABLED", ACCOUNTING, BOOLEAN, "true").title("Kur Farkı Faturası Otomasyonu")
            .desc("Dövizli fatura farklı kurla kapandığında KDV'li kur farkı faturası otomatik önerilsin mi (KDV GUT III/A-5.3).")
            .consumedBy("service.FxDifferenceInvoiceService").build(),

        of("FX_FORWARD_FILL_DAYS", ACCOUNTING, DECIMAL, "7").title("Kur Forward-Fill Gün Sınırı").unit("gün").min("0").advanced()
            .desc("Kur bulunamayan bir tarih için en fazla kaç iş günü geriye giderek son kur kullanılır. (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("FX_PAYMENT_GAIN_ACCOUNT", ACCOUNTING, STRING, "646.01").title("Tahsilat/Ödeme Kur Farkı Kârı Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE)
            .desc("Tahsilat/Ödeme sırasında gerçekleşen kur farkı KÂR ise yazılacak TDHP hesabı (kambiyo kârı).")
            .consumedBy("web.PaymentController").build(),

        of("FX_PAYMENT_LOSS_ACCOUNT", ACCOUNTING, STRING, "656.01").title("Tahsilat/Ödeme Kur Farkı Zararı Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE)
            .desc("Tahsilat/Ödeme sırasında gerçekleşen kur farkı ZARAR ise yazılacak TDHP hesabı (kambiyo zararı).")
            .consumedBy("web.PaymentController").build(),

        of("FX_RATE_POLICY", ACCOUNTING, ENUM, "SAME_DAY").enumOpts("SAME_DAY,PREVIOUS_DAY_FIXED")
            .title("Kur Politikası")
            .desc("Bugün tarihli bir belge hangi kuru kullansın? SAME_DAY: TCMB o günün kurunu yayınlar "
                + "yayınlamaz (~15:30) kullanılır - aynı gün sabah/akşam farklı kur görülebilir. "
                + "PREVIOUS_DAY_FIXED: gün boyunca TÜM belgeler bir önceki iş gününün (zaten bilinen, "
                + "sabit) kurunu kullanır - gün içi tutarsızlık olmaz.")
            .consumedBy("service.ExchangeRateService").build(),

        of("FX_REVAL_AP_ACCOUNT", ACCOUNTING, STRING, "320.01").title("Kur Değerleme - Satıcılar Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE).desc("Kur değerlemesinde satıcılar (ticari borç) TDHP hesabı.")
            .consumedBy("service.FxRevaluationService").build(),

        of("FX_REVAL_AR_ACCOUNT", ACCOUNTING, STRING, "120.01").title("Kur Değerleme - Alıcılar Hesabı")
            .regex(CatalogRegex.ACCOUNT_CODE).desc("Kur değerlemesinde alıcılar (ticari alacak) TDHP hesabı.")
            .consumedBy("service.FxRevaluationService").build(),

        of("NOTE_REDISCOUNT_ANNUAL_RATE", ACCOUNTING, DECIMAL, "42.0").title("Senet Reeskont Yıllık Faiz Oranı").unit("%").range("0", "200")
            .desc("Senet reeskontunda kullanılan yıllık iç iskonto faiz oranı % (VUK 281/285).")
            .consumedBy("service.NoteRediscountService").build(),

        of("NOTE_REDISCOUNT_ONLY_SENET", ACCOUNTING, BOOLEAN, "true").title("Reeskont Yalnızca Senet")
            .desc("Reeskont yalnız SENET enstrümanlarına uygulansın (çekler ihtiyari). Kapalıysa çekler de dahil.")
            .consumedBy("service.NoteRediscountService").build(),

        of("TAX_ACCOMMODATION_RATE", ACCOUNTING, DECIMAL, "2.0").title("Konaklama Vergisi Oranı").unit("%").range("0", "100")
            .desc("Konaklama vergisi oranı % (7194 s.K.). Faturada KDV matrahına dahil edilmeden ayrı gösterilir.")
            .consumedBy("web.SalesInvoiceController").build(),

        of("TAX_BABS_THRESHOLD", ACCOUNTING, DECIMAL, "5000").title("Ba/Bs Bildirim Eşiği").unit("TL").min("0")
            .desc("Ba/Bs formu eşiği (KDV hariç). Bir mükellefe ait aylık toplam alım/satım bu tutarı aşıyorsa forma dahil edilir.")
            .consumedBy("service.TaxDeclarationService").build(),

        of("TAX_MUSTAHSIL_WITHHOLDING_RATE", ACCOUNTING, DECIMAL, "2").title("e-Müstahsil Stopaj Oranı").unit("%").range("0", "100")
            .desc("e-Müstahsil (defter tutmayan çiftçiden alım) GVK 94 stopaj oranı %.")
            .consumedBy("service.ProfessionalReceiptService").build(),

        of("TAX_SMM_WITHHOLDING_RATE", ACCOUNTING, DECIMAL, "20").title("e-SMM Stopaj Oranı").unit("%").range("0", "100")
            .desc("e-SMM (serbest meslek) GVK 94 gelir vergisi stopaj oranı %.")
            .consumedBy("service.ProfessionalReceiptService").build(),

        of("TAX_SPECIAL_ENABLED", ACCOUNTING, BOOLEAN, "false").title("Özel Vergiler (ÖTV/Konaklama) Aktif")
            .desc("ÖTV / Konaklama / ÖİV çoklu vergi motoru aktif mi. (Fatura alanları üzerinden dolaylı çalışır.)")
            .consumedBy().build(),

        of("VERGI_TEVKIFAT_ALT_SINIR", ACCOUNTING, DECIMAL, "6900").title("KDV Tevkifatı Alt Sınırı").unit("TL").min("0")
            .desc("KDV tevkifatı alt sınırı - bu tutarın altındaki KDV dahil işlemlerde kısmi tevkifat uygulanmaz.")
            .consumedBy("web.SalesInvoiceController", "web.PurchaseInvoiceController").build()
    );
}
