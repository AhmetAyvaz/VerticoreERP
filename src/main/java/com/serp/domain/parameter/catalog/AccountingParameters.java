package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.BOOLEAN;
import static com.serp.domain.parameter.ParameterDataType.DECIMAL;
import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.ACCOUNTING;

import java.util.List;

/** bkz. test.md FP-01 - ACCOUNTING modülü parametre kataloğu. */
final class AccountingParameters {

    private AccountingParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("ACCT_ALLOW_NON_LEAF_ACCOUNT_ENTRY", ACCOUNTING, BOOLEAN, "false")
            .title("Ana Hesaba Doğrudan Fiş Girişi")
            .desc("Grup/Sınıf/Ana Hesap (alt hesap olmayan) kodlarına doğrudan yevmiye satırı yazılabilsin mi?")
            .consumedBy("web.JournalEntryController").build(),

        of("ACCT_ALLOW_UNBALANCED_JOURNAL", ACCOUNTING, BOOLEAN, "false")
            .title("Dengesiz Fişe İzin Ver")
            .desc("ARTIK ETKİSİZ: borç ve alacak toplamı eşit olmayan fiş hiçbir durumda kaydedilmez (çift kayıt ilkesi). Parametre eski kayıtlar için tutuluyor.")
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
            .desc("Kurumlar vergisi oranı % - yıl sonu kapanışında dönem kârından 370 (Vergi Karşılığı) ayrılır; 590'a vergi sonrası kâr aktarılır.")
            .consumedBy("service.FiscalYearClosingService").build(),

        of("ACCT_DEPRECIATION_BASIS", ACCOUNTING, ENUM, "VUK").enumOpts("VUK,TFRS").title("Amortisman Esası (Varsayılan)")
            .desc("Yeni duran varlıkların amortisman esası: VUK (yıllık, mali yıl esaslı, hurda yok, kıst yalnız binek oto) veya TFRS (aylık kıst, hurda düşülür). Varlık kartında değiştirilebilir.")
            .consumedBy("service.DepreciationService").build(),

        of("LEGAL_EARSIV_CANCEL_DAYS", ACCOUNTING, INTEGER, "7").title("e-Arşiv Fatura İptal Süresi (Yasal)").unit("gün").range("0", "60")
            .desc("Yasal parametre: e-Arşiv faturanın düzenleme tarihinden itibaren iptal edilebileceği gün sayısı (GİB e-Arşiv İptal/İtiraz Kılavuzu). Mevzuat değişmedikçe dokunmayın.")
            .consumedBy("service.SalesInvoiceService").build(),

        of("LEGAL_DECLINING_MAX_RATE", ACCOUNTING, DECIMAL, "50").title("Azalan Bakiyeler Amortisman Oran Tavanı (Yasal)").unit("%").range("0", "100")
            .desc("Yasal parametre: VUK 315'e göre azalan bakiyeler yönteminde uygulanabilecek en yüksek amortisman oranı.")
            .consumedBy("service.DepreciationService").build(),

        of("ACCT_ROUNDING_TOLERANCE", ACCOUNTING, DECIMAL, "1.00").title("Yevmiye Yuvarlama Toleransı").unit("TL").range("0", "100")
            .desc("Fişte borç-alacak farkı bu tutara kadarsa fark yuvarlama hesabına yazılır; üstündeyse fiş reddedilir.")
            .consumedBy("service.FinanceJournalPostingService", "engine.dynamic.DynamicPostingEngine").build(),

        of("ACCT_SUBLEDGER_TOLERANCE", ACCOUNTING, DECIMAL, "1.00").title("Alt Defter Mutabakat Toleransı").unit("TL").range("0", "1000")
            .desc("Alt defter (cari, kasa, banka, stok) ile mizan farkı bu tutarı aşarsa mutabakat raporunda FARKLI görünür.")
            .consumedBy("service.SubLedgerReconciliationService").build(),

        of("ACCT_LOCK_DATE", ACCOUNTING, STRING, "").title("Muhasebe Kilit Tarihi").regex(CatalogRegex.DATE_OR_EMPTY)
            .desc("Bu tarihte veya öncesinde tarihli yevmiye fişi girilemez/değiştirilemez/iptal edilemez. Boş = kilit yok.")
            .consumedBy("service.AccountingPeriodLockService", "service.edefter.EdefterPeriodService").build(),

        of("ACCT_SUB_ACCOUNT_LENGTH_RULE", ACCOUNTING, STRING, "3.2.2").title("Alt Hesap Kod Formatı")
            .desc("TDHP'de Grup.Sınıf.Ana Hesap.Alt Hesap basamak uzunluklarını tanımlayan format. (Henüz iş mantığına bağlı değil.)")
            .consumedBy().build(),

        of("FX_DIFF_INVOICE_ENABLED", ACCOUNTING, BOOLEAN, "true").title("Kur Farkı Faturası Otomasyonu")
            .desc("Dövizli fatura farklı kurla kapandığında KDV'li kur farkı faturası otomatik önerilsin mi (KDV GUT III/A-5.3).")
            .consumedBy("service.FxDifferenceInvoiceService").build(),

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

        of("VERGI_TEVKIFAT_ALT_SINIR", ACCOUNTING, DECIMAL, "6900").title("KDV Tevkifatı Alt Sınırı").unit("TL").min("0")
            .desc("KDV tevkifatı alt sınırı - bu tutarın altındaki KDV dahil işlemlerde kısmi tevkifat uygulanmaz.")
            .consumedBy("web.SalesInvoiceController", "web.PurchaseInvoiceController").build()
    );
}
