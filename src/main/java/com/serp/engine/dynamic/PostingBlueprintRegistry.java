package com.serp.engine.dynamic;

import com.serp.domain.accounting.AmountBasis;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.PostingSide;
import com.serp.engine.PostingContext;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 241 - bir olayın kaç satır ürettiğini, hangi tarafta, hangi bileşenlerle
 * tanımlayan kayıt defteri. Bugünkü `posting_rules`/`posting_rule_lines`'ın (Yevmiye Otomasyonu)
 * KOD-düzeyi karşılığı - ama bileşenler (bkz. {@link PostingComponentFactory}) MEVCUT router/
 * resolver'ları yeniden kullandığından, aynı satırı üretmek için çok daha az/basit kod yeterli
 * (bir kural satırı ~1 satır Java, "hesabın nereye gideceği" ayrıca hiç yazılmıyor).
 *
 * <p><b>Kademeli geçiş (bkz. plan dosyası Faz 2-4)</b>: bu registry SADECE yeni motora
 * TAŞINMIŞ olay tiplerini içerir - burada olmayan bir {@code PostingEventType} için {@link
 * DynamicPostingEngine#resolve} boş {@link java.util.Optional} döner, çağıran
 * ({@code JournalPostingService}) o durumda eski {@code PostingRuleEngine}'e düşmeye devam eder
 * (bkz. `JournalPostingService` içindeki geçiş anahtarı - Faz 2'de eklenecek). Böylece taşıma
 * TEK TEK olay bazında, geri dönüşü kolay, birbirinden bağımsız yapılabilir.
 *
 * <p><b>Faz 1 kapsamı - ilk kanıtlanan olay ailesi</b>: Stok Fişleri (SCRAP/SURPLUS/OPENING ×
 * APPROVED/CANCELLED, bkz. madde 239 FAZ 3, `V125__madde137_stock_voucher_engine.sql` +
 * `V207__stock_voucher_product_subaccount_tokens.sql`'in tanımladığı 6 kuralın BİREBİR karşılığı
 * - satır satır, hesap/taraf/tutar bazı AYNI).
 */
@Component
public class PostingBlueprintRegistry {

    private final Map<PostingEventType, List<PostingComponent>> blueprints = new EnumMap<>(PostingEventType.class);

    public PostingBlueprintRegistry(PostingComponentFactory f) {
        // bkz. V125 satır 78-85 (STOCK_VOUCHER_SCRAP_APPROVED): 689.05 BORÇ (COST_TOTAL) /
        // {PRODUCT_SUBACCOUNT_153} ALACAK (COST_TOTAL) / 689.05 BORÇ (VAT_TOTAL) / 391.20 ALACAK
        // (VAT_TOTAL) - KDV 30/c düzeltmesi (yalnızca vatAdjustment=true VE vatTotal>0 iken devreye
        // girer, StockVoucherService zaten vatTotal'ı o durumda dolduruyor - bkz. appliesTo).
        blueprints.put(PostingEventType.STOCK_VOUCHER_SCRAP_APPROVED, List.of(
                f.fixedAccount("689.05", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.productSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL),
                f.fixedAccount("689.05", PostingSide.DEBIT, AmountBasis.VAT_TOTAL),
                f.fixedAccount("391.20", PostingSide.CREDIT, AmountBasis.VAT_TOTAL)));

        // bkz. V125 satır 91-98 (STOCK_VOUCHER_SCRAP_CANCELLED) - APPROVED'ın BİREBİR tersi.
        blueprints.put(PostingEventType.STOCK_VOUCHER_SCRAP_CANCELLED, List.of(
                f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.fixedAccount("689.05", PostingSide.CREDIT, AmountBasis.COST_TOTAL),
                f.fixedAccount("391.20", PostingSide.DEBIT, AmountBasis.VAT_TOTAL),
                f.fixedAccount("689.05", PostingSide.CREDIT, AmountBasis.VAT_TOTAL)));

        // bkz. V125 satır 106-111 (STOCK_VOUCHER_SURPLUS_APPROVED).
        blueprints.put(PostingEventType.STOCK_VOUCHER_SURPLUS_APPROVED, List.of(
                f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.fixedAccount("679.02", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. V125 satır 118-123 (STOCK_VOUCHER_SURPLUS_CANCELLED).
        blueprints.put(PostingEventType.STOCK_VOUCHER_SURPLUS_CANCELLED, List.of(
                f.fixedAccount("679.02", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.productSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. V125 satır 131-136 (STOCK_VOUCHER_OPENING_APPROVED).
        blueprints.put(PostingEventType.STOCK_VOUCHER_OPENING_APPROVED, List.of(
                f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.fixedAccount("500.01", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. V125 satır 143-148 (STOCK_VOUCHER_OPENING_CANCELLED).
        blueprints.put(PostingEventType.STOCK_VOUCHER_OPENING_CANCELLED, List.of(
                f.fixedAccount("500.01", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.productSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. V105__madde132_kur_farki_degerleme.sql - TEK olay tipi, KOŞULA (fx_result) göre
        // 2 KARŞILIKLI ŞABLON arasında dallanıyor ("yapısal iki istisna"dan biri, bkz. plan
        // dosyası) - `f.when(...)` dekoratörüyle 4 bileşen (2 GAIN + 2 LOSS) tanımlanır, aynı
        // anda en fazla biri appliesTo=true döner (GAIN/LOSS birbirini dışlar).
        blueprints.put(PostingEventType.FX_REVALUATION_POSTED, List.of(
                f.when("fx_result", "GAIN", f.extraFieldAccount("party_account_code", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)),
                f.when("fx_result", "GAIN", f.fixedAccount("646.01", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)),
                f.when("fx_result", "LOSS", f.fixedAccount("656.01", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)),
                f.when("fx_result", "LOSS", f.extraFieldAccount("party_account_code", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL))));

        // bkz. PROGRESS madde 114 bölüm 3 - Cari Bakiyeden Fatura Kapama: {PARTY_ACCOUNT} HEM
        // borç HEM alacak tarafında (fişte 100/102 hiç yer almaz, tek carinin fazla bakiyesi
        // kendi hesabı içinde mahsup edilir - bkz. BalanceOffsetController).
        blueprints.put(PostingEventType.CUSTOMER_BALANCE_OFFSET, List.of(
                f.extraFieldAccount("party_account_code", PostingSide.DEBIT, AmountBasis.OFFSET_AMOUNT),
                f.extraFieldAccount("party_account_code", PostingSide.CREDIT, AmountBasis.OFFSET_AMOUNT)));

        // bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN)" master promptu - {TARGET_ACCOUNT}/
        // {SOURCE_ACCOUNT} işlem anında kullanıcının seçtiği Giriş/Çıkış kartı.
        blueprints.put(PostingEventType.INTERNAL_TRANSFER_POSTED, List.of(
                f.extraFieldAccount("target_account_code", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL),
                f.extraFieldAccount("source_account_code", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)));

        // bkz. PROGRESS madde 239 FAZ 1 - DepreciationService#postPeriod ARTIK HİÇBİR ZAMAN
        // PostingRuleEngine'e düşmüyor (`posting_rules`'taki "Donem Sonu Amortisman Fisi" satırı
        // bu yüzden ÖLÜ/erişilemez - eski motorda BİLE aktif olarak kullanılmıyor, "Yevmiye
        // Otomasyonu" ekranında görünmesi yanıltıcı). Her varlığın KENDİ expenseAccount/
        // accumDeprAccount alanına göre çağıran zaten hesap bazında birleştiriyor - tek bileşen
        // yeterli, koşul/bulk-rule fallback YOK.
        blueprints.put(PostingEventType.DEPRECIATION_POSTED, List.of(f.preResolvedLines()));

        // bkz. PROGRESS madde 239 FAZ 2 - SeveranceService#post: `hasAnyMapping` opt-in deseni
        // (madde 238'den beri) - eşleştirme VARSA çağıran PayrollAccountMappingResolverService
        // ile ÖNCEDEN birleştirip preResolvedLines'a yazar (bileşen sadece taşır); eşleştirme
        // YOKSA (varsayılan) bugünkü sabit 770.10/335.01/360.01 - BU YOL HÂLÂ PostingRuleEngine
        // üzerinden çalışıyor (bkz. `postViaBulkRule`), bu yüzden `guardedBy` ile SADECE
        // preResolvedLines BOŞSA devreye giriyor (madde 239'un `hasAnyMapping` dalıyla BİREBİR
        // aynı "ya/ya da" mantığı).
        java.util.function.Predicate<com.serp.engine.PostingContext> noPreResolvedLines =
                ctx -> ctx.getPreResolvedLines() == null || ctx.getPreResolvedLines().isEmpty();
        blueprints.put(PostingEventType.SEVERANCE_POSTED, List.of(
                f.preResolvedLines(),
                f.guardedBy(noPreResolvedLines, f.fixedAccount("770.10", PostingSide.DEBIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(noPreResolvedLines, f.fixedAccount("335.01", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)),
                f.guardedBy(noPreResolvedLines, f.fixedAccount("360.01", PostingSide.CREDIT, AmountBasis.COST_TOTAL))));

        // bkz. PROGRESS madde 131 (test.md CODE-04) - "Toplu Maaş Tahakkuk Fişi". NOT: bu blueprint
        // BİLİNÇLİ olarak (Faz 0'da eklenen açık isimli extraFields DEĞİL) bugünkü net/vat/grand/
        // cost overload'ını okuyan AmountBasis.NET_TOTAL/vb kullanıyor - eski motorla TAM aynı
        // baz, gölge testin doğrudan (dönüştürme YAPMADAN) karşılaştırılabilmesi için. Bu olay
        // HENÜZ per-event blueprint izolasyonu dışında bir riske girmiyor (bkz. plan dosyası "alan
        // çakışması" notu - risk YALNIZCA tek bir bileşenin TÜM olaylara körlemesine uygulanmasıyla
        // doğardı, burada YOK); extraFields'e taşıma + eski alanların kaldırılması AYRI, sonraki
        // bir temizlik adımı (cutover sonrası) olarak bırakıldı.
        blueprints.put(PostingEventType.HR_PAYROLL_POSTED, List.of(
                f.fixedAccount("770.01", PostingSide.DEBIT, AmountBasis.NET_TOTAL),
                f.fixedAccount("335.01", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL),
                f.fixedAccount("361.01", PostingSide.CREDIT, AmountBasis.VAT_TOTAL),
                f.fixedAccount("360.01", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. PROGRESS madde 140 - e-Müstahsil Makbuzu (GVK 94, KDV'siz).
        blueprints.put(PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED, List.of(
                f.fixedAccount("153.01", PostingSide.DEBIT, AmountBasis.NET_TOTAL),
                f.fixedAccount("360.09", PostingSide.CREDIT, AmountBasis.COST_TOTAL),
                f.extraFieldAccount("selected_account_code", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)));
        blueprints.put(PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED, List.of(
                f.fixedAccount("153.01", PostingSide.CREDIT, AmountBasis.NET_TOTAL),
                f.fixedAccount("360.09", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.extraFieldAccount("selected_account_code", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)));

        // bkz. PROGRESS madde 140 - e-Serbest Meslek Makbuzu (e-SMM).
        blueprints.put(PostingEventType.PROFESSIONAL_RECEIPT_SMM_POSTED, List.of(
                f.fixedAccount("770.30", PostingSide.DEBIT, AmountBasis.NET_TOTAL),
                f.fixedAccount("191.20", PostingSide.DEBIT, AmountBasis.VAT_TOTAL),
                f.fixedAccount("360.09", PostingSide.CREDIT, AmountBasis.COST_TOTAL),
                f.extraFieldAccount("selected_account_code", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)));
        blueprints.put(PostingEventType.PROFESSIONAL_RECEIPT_SMM_CANCELLED, List.of(
                f.fixedAccount("770.30", PostingSide.CREDIT, AmountBasis.NET_TOTAL),
                f.fixedAccount("191.20", PostingSide.CREDIT, AmountBasis.VAT_TOTAL),
                f.fixedAccount("360.09", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.extraFieldAccount("selected_account_code", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)));

        registerSalesInvoiceFamily(f);
        registerCogsAndSpecialTaxFamily(f);
    }

    /** bkz. Yevmiye Otomasyonu'nun bugünkü SALES_INVOICE_APPROVED 5-kural ÖNCELİK zinciri
     * (5/6/7/10/20) - PostingRuleEngine "ilk eşleşen kazanır" mantığıyla çalışıyordu; bileşen
     * modeli TOPLAMSAL olduğundan, HER dalın guard'ı diğer TÜM daha-yüksek-öncelikli dalların
     * OLUMSUZUYLA birleştirilerek KARŞILIKLI DIŞLAYICI hale getirildi (bkz. PROGRESS madde 241
     * FAZ 3 yorumu/commit mesajı - guard cebiri elle türetildi, gölge testlerle doğrulandı). */
    private void registerSalesInvoiceFamily(PostingComponentFactory f) {
        Predicate<PostingContext> withholding = ctx -> "true".equals(ctx.getField("withholding_present"));
        Predicate<PostingContext> isCredit = ctx -> "CREDIT".equals(ctx.getField("payment_type"));
        Predicate<PostingContext> isCash = ctx -> "CASH".equals(ctx.getField("payment_type"));
        Predicate<PostingContext> knownCashSource = ctx -> {
            Object src = ctx.getField("source");
            return src != null && Set.of("STANDARD", "VAN_SALES", "POS").contains(src.toString());
        };
        Predicate<PostingContext> isIstisna = ctx -> "ISTISNA".equals(ctx.getField("invoice_type"));

        // Öncelik 5 - Tevkifatli Satis Faturasi (Vadeli): withholding AND CREDIT.
        Predicate<PostingContext> guardTevkifatliVadeli = withholding.and(isCredit);
        // Öncelik 6 - Tevkifatli Satis Faturasi (Pesin): withholding AND CASH AND kaynak bilinen
        // (CREDIT ile zaten ayrık, üst dalla çakışmaz).
        Predicate<PostingContext> guardTevkifatliPesin = withholding.and(isCash).and(knownCashSource);
        // Öncelik 7 - Istisna: NOT withholding AND ISTISNA (withholding varsa üst 2 dal zaten
        // kazanmış olurdu, bkz. sınıf yorumu türetme notu).
        Predicate<PostingContext> guardIstisna = withholding.negate().and(isIstisna);
        // Öncelik 10 - Vadeli: CREDIT AND NOT withholding AND NOT ISTISNA.
        Predicate<PostingContext> guardVadeli = isCredit.and(withholding.negate()).and(isIstisna.negate());
        // Öncelik 20 - Peşin: CASH AND kaynak bilinen AND NOT withholding AND NOT ISTISNA.
        Predicate<PostingContext> guardPesin = isCash.and(knownCashSource).and(withholding.negate()).and(isIstisna.negate());

        blueprints.put(PostingEventType.SALES_INVOICE_APPROVED, List.of(
                f.guardedBy(guardTevkifatliVadeli, f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.DEBIT, AmountBasis.GRAND_MINUS_WITHHOLDING)),
                f.guardedBy(guardTevkifatliVadeli, f.productSubAccount("600", PostingSide.CREDIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(guardTevkifatliVadeli, f.vatSubAccount("391", PostingSide.CREDIT, AmountBasis.VAT_MINUS_WITHHOLDING)),

                f.guardedBy(guardTevkifatliPesin, f.token("100.01", PostingSide.DEBIT, AmountBasis.GRAND_MINUS_WITHHOLDING)),
                f.guardedBy(guardTevkifatliPesin, f.productSubAccount("600", PostingSide.CREDIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(guardTevkifatliPesin, f.vatSubAccount("391", PostingSide.CREDIT, AmountBasis.VAT_MINUS_WITHHOLDING)),

                f.guardedBy(guardIstisna, f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.DEBIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(guardIstisna, f.productSubAccount("600", PostingSide.CREDIT, AmountBasis.NET_TOTAL)),

                f.guardedBy(guardVadeli, f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)),
                f.guardedBy(guardVadeli, f.productSubAccount("600", PostingSide.CREDIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(guardVadeli, f.vatSubAccount("391", PostingSide.CREDIT, AmountBasis.VAT_TOTAL)),

                f.guardedBy(guardPesin, f.token("100.01", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)),
                f.guardedBy(guardPesin, f.productSubAccount("600", PostingSide.CREDIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(guardPesin, f.vatSubAccount("391", PostingSide.CREDIT, AmountBasis.VAT_TOTAL))));

        // bkz. SALES_INVOICE_CANCELLED - yalnızca 2 dal var (Vadeli/Nakit, öncelik 10/20) -
        // tevkifatlı/istisna faturalar da İPTALDE bu genel 2 daldan birine düşer (posting_rules'ta
        // ayrı bir tevkifat/istisna iptal kuralı YOK - eski motorun kendi tasarımı, BİREBİR taşındı).
        Predicate<PostingContext> cancelVadeli = isCredit;
        Predicate<PostingContext> cancelPesin = isCash.and(knownCashSource);
        blueprints.put(PostingEventType.SALES_INVOICE_CANCELLED, List.of(
                f.guardedBy(cancelVadeli, f.productSubAccount("600", PostingSide.DEBIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(cancelVadeli, f.vatSubAccount("391", PostingSide.DEBIT, AmountBasis.VAT_TOTAL)),
                f.guardedBy(cancelVadeli, f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)),

                f.guardedBy(cancelPesin, f.productSubAccount("600", PostingSide.DEBIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(cancelPesin, f.vatSubAccount("391", PostingSide.DEBIT, AmountBasis.VAT_TOTAL)),
                f.guardedBy(cancelPesin, f.token("100.01", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL))));

        // bkz. Satış İadesi - koşulsuz, TEK şablon (KDV+STMM ters kaydı birlikte).
        blueprints.put(PostingEventType.SALES_RETURN_APPROVED, List.of(
                f.vatSubAccount("610", PostingSide.DEBIT, AmountBasis.NET_TOTAL),
                f.vatSubAccount("391", PostingSide.DEBIT, AmountBasis.VAT_TOTAL),
                f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL),
                f.vatSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.fixedAccount("621.01", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));
    }

    /** bkz. COGS/Kampanya Hediye Maliyeti/ÖTV Reklasifikasyonu - hepsi koşulsuz, TEK şablonlu. */
    private void registerCogsAndSpecialTaxFamily(PostingComponentFactory f) {
        blueprints.put(PostingEventType.COGS_POSTED, List.of(
                f.productSubAccount("621", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.productSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));
        blueprints.put(PostingEventType.COGS_CANCELLED, List.of(
                f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.productSubAccount("621", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. madde 143 FAZ 4 - kampanya hediyesi, madde 235'in kapsamı DIŞINDA bırakılmıştı
        // (631/153, ürün-kategori override'ı YOK, hâlâ {VAT_SUBACCOUNT_153} kullanıyor).
        blueprints.put(PostingEventType.PROMO_GIFT_COGS_POSTED, List.of(
                f.fixedAccount("631.01", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.vatSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));
        blueprints.put(PostingEventType.PROMO_GIFT_COGS_CANCELLED, List.of(
                f.vatSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.fixedAccount("631.01", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        blueprints.put(PostingEventType.SPECIAL_TAX_POSTED, List.of(
                f.fixedAccount("600.01", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL),
                f.specialTaxSubAccount("360", PostingSide.CREDIT, AmountBasis.SPECIAL_TAX_TOTAL),
                f.fixedAccount("360.06", PostingSide.CREDIT, AmountBasis.ACCOMMODATION_TAX_TOTAL)));
        blueprints.put(PostingEventType.SPECIAL_TAX_CANCELLED, List.of(
                f.specialTaxSubAccount("360", PostingSide.DEBIT, AmountBasis.SPECIAL_TAX_TOTAL),
                f.fixedAccount("360.06", PostingSide.DEBIT, AmountBasis.ACCOMMODATION_TAX_TOTAL),
                f.fixedAccount("600.01", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)));
    }

    /** {@code null} = bu olay tipi henüz yeni motora taşınmadı, çağıran eski motora düşmeli. */
    public List<PostingComponent> componentsFor(PostingEventType eventType) {
        return blueprints.get(eventType);
    }
}
