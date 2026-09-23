package com.serp.engine.dynamic;

import com.serp.domain.accounting.AccountRole;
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
                f.role(AccountRole.STOCK_SCRAP_EXPENSE, PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.productSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL),
                f.role(AccountRole.STOCK_SCRAP_EXPENSE, PostingSide.DEBIT, AmountBasis.VAT_TOTAL),
                f.role(AccountRole.STOCK_SCRAP_VAT_OFFSET, PostingSide.CREDIT, AmountBasis.VAT_TOTAL)));

        // bkz. V125 satır 91-98 (STOCK_VOUCHER_SCRAP_CANCELLED) - APPROVED'ın BİREBİR tersi.
        blueprints.put(PostingEventType.STOCK_VOUCHER_SCRAP_CANCELLED, List.of(
                f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.role(AccountRole.STOCK_SCRAP_EXPENSE, PostingSide.CREDIT, AmountBasis.COST_TOTAL),
                f.role(AccountRole.STOCK_SCRAP_VAT_OFFSET, PostingSide.DEBIT, AmountBasis.VAT_TOTAL),
                f.role(AccountRole.STOCK_SCRAP_EXPENSE, PostingSide.CREDIT, AmountBasis.VAT_TOTAL)));

        // bkz. V125 satır 106-111 (STOCK_VOUCHER_SURPLUS_APPROVED).
        blueprints.put(PostingEventType.STOCK_VOUCHER_SURPLUS_APPROVED, List.of(
                f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.role(AccountRole.STOCK_SURPLUS_INCOME, PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. V125 satır 118-123 (STOCK_VOUCHER_SURPLUS_CANCELLED).
        blueprints.put(PostingEventType.STOCK_VOUCHER_SURPLUS_CANCELLED, List.of(
                f.role(AccountRole.STOCK_SURPLUS_INCOME, PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.productSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. V125 satır 131-136 (STOCK_VOUCHER_OPENING_APPROVED).
        blueprints.put(PostingEventType.STOCK_VOUCHER_OPENING_APPROVED, List.of(
                f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.role(AccountRole.STOCK_OPENING_COUNTERPART, PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. V125 satır 143-148 (STOCK_VOUCHER_OPENING_CANCELLED).
        blueprints.put(PostingEventType.STOCK_VOUCHER_OPENING_CANCELLED, List.of(
                f.role(AccountRole.STOCK_OPENING_COUNTERPART, PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.productSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. V105__madde132_kur_farki_degerleme.sql - TEK olay tipi, KOŞULA (fx_result) göre
        // 2 KARŞILIKLI ŞABLON arasında dallanıyor ("yapısal iki istisna"dan biri, bkz. plan
        // dosyası) - `f.when(...)` dekoratörüyle 4 bileşen (2 GAIN + 2 LOSS) tanımlanır, aynı
        // anda en fazla biri appliesTo=true döner (GAIN/LOSS birbirini dışlar).
        blueprints.put(PostingEventType.FX_REVALUATION_POSTED, List.of(
                f.when("fx_result", "GAIN", f.extraFieldAccount("party_account_code", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)),
                f.when("fx_result", "GAIN", f.role(AccountRole.FX_GAIN, PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)),
                f.when("fx_result", "LOSS", f.role(AccountRole.FX_LOSS, PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)),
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
                f.guardedBy(noPreResolvedLines, f.role(AccountRole.SEVERANCE_EXPENSE, PostingSide.DEBIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(noPreResolvedLines, f.role(AccountRole.PAYROLL_NET_PAYABLE, PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)),
                f.guardedBy(noPreResolvedLines, f.role(AccountRole.PAYROLL_TAX_PAYABLE, PostingSide.CREDIT, AmountBasis.COST_TOTAL))));

        // bkz. PROGRESS madde 131 (test.md CODE-04) - "Toplu Maaş Tahakkuk Fişi". NOT: bu blueprint
        // BİLİNÇLİ olarak (Faz 0'da eklenen açık isimli extraFields DEĞİL) bugünkü net/vat/grand/
        // cost overload'ını okuyan AmountBasis.NET_TOTAL/vb kullanıyor - eski motorla TAM aynı
        // baz, gölge testin doğrudan (dönüştürme YAPMADAN) karşılaştırılabilmesi için. Bu olay
        // HENÜZ per-event blueprint izolasyonu dışında bir riske girmiyor (bkz. plan dosyası "alan
        // çakışması" notu - risk YALNIZCA tek bir bileşenin TÜM olaylara körlemesine uygulanmasıyla
        // doğardı, burada YOK); extraFields'e taşıma + eski alanların kaldırılması AYRI, sonraki
        // bir temizlik adımı (cutover sonrası) olarak bırakıldı.
        blueprints.put(PostingEventType.HR_PAYROLL_POSTED, List.of(
                f.role(AccountRole.PAYROLL_EXPENSE, PostingSide.DEBIT, AmountBasis.NET_TOTAL),
                f.role(AccountRole.PAYROLL_NET_PAYABLE, PostingSide.CREDIT, AmountBasis.GRAND_TOTAL),
                f.role(AccountRole.PAYROLL_SGK_PAYABLE, PostingSide.CREDIT, AmountBasis.VAT_TOTAL),
                f.role(AccountRole.PAYROLL_TAX_PAYABLE, PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        // bkz. PROGRESS madde 140 - e-Müstahsil Makbuzu (GVK 94, KDV'siz).
        blueprints.put(PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED, List.of(
                f.role(AccountRole.MUSTAHSIL_STOCK, PostingSide.DEBIT, AmountBasis.NET_TOTAL),
                f.role(AccountRole.WITHHOLDING_GVK94_PAYABLE, PostingSide.CREDIT, AmountBasis.COST_TOTAL),
                f.extraFieldAccount("selected_account_code", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)));
        blueprints.put(PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED, List.of(
                f.role(AccountRole.MUSTAHSIL_STOCK, PostingSide.CREDIT, AmountBasis.NET_TOTAL),
                f.role(AccountRole.WITHHOLDING_GVK94_PAYABLE, PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.extraFieldAccount("selected_account_code", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)));

        // bkz. PROGRESS madde 140 - e-Serbest Meslek Makbuzu (e-SMM).
        blueprints.put(PostingEventType.PROFESSIONAL_RECEIPT_SMM_POSTED, List.of(
                f.role(AccountRole.SMM_EXPENSE, PostingSide.DEBIT, AmountBasis.NET_TOTAL),
                f.role(AccountRole.SMM_INPUT_VAT, PostingSide.DEBIT, AmountBasis.VAT_TOTAL),
                f.role(AccountRole.WITHHOLDING_GVK94_PAYABLE, PostingSide.CREDIT, AmountBasis.COST_TOTAL),
                f.extraFieldAccount("selected_account_code", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)));
        blueprints.put(PostingEventType.PROFESSIONAL_RECEIPT_SMM_CANCELLED, List.of(
                f.role(AccountRole.SMM_EXPENSE, PostingSide.CREDIT, AmountBasis.NET_TOTAL),
                f.role(AccountRole.SMM_INPUT_VAT, PostingSide.CREDIT, AmountBasis.VAT_TOTAL),
                f.role(AccountRole.WITHHOLDING_GVK94_PAYABLE, PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.extraFieldAccount("selected_account_code", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)));

        registerSalesInvoiceFamily(f);
        registerCogsAndSpecialTaxFamily(f);
        registerFinancePaymentFamily(f);
        registerPathwayCFamily(f);
    }

    /** bkz. PROGRESS madde 241 FAZ 4 - (C) mekanizmasının ("FinanceJournalPostingService.post
     * (companyId, date, event, sourceId, description, createdBy, List&lt;Line&gt;)") kapsadığı
     * 7 olay tipi: `posting_rules`'ta BUNLARIN HİÇBİRİ için satır YOK (SQL ile doğrulandı - eski
     * `PostingRuleEngine` bu olaylar için ZATEN hep {@link java.util.Optional#empty()} döner),
     * dolayısıyla shadow-compare YAPILAMAZ (kıyaslanacak bir "eski davranış" yok). Üçü de
     * ({@code CheckNoteController}/{@code NoteRediscountService}/
     * {@code MealTicketReconciliationService}) zaten çağıran tarafında TAM olarak hangi hesabın
     * borç/alacak alacağını (banka kartı seçimi, komisyon var/yok, enstrüman yönü ALINAN/VERİLEN)
     * kendi iş kuralıyla çözüp `List&lt;Line&gt;` üretiyor - bu, Amortisman/Kıdem-İhbar'daki
     * "hesaba göre merge" deseniyle BİREBİR aynı şekil; bu yüzden burada da TEK bileşen
     * ({@link PostingComponentFactory#preResolvedLines()}) yeterli, ayrı bir routing bileşeni
     * İCAT ETMEYE gerek yok (bkz. plan dosyası - kuruş-yuvarlama güvenlik ağı {@link
     * DynamicPostingEngine#resolve} içinde EVRENSEL hale getirildi, bu 7 olay dahil TÜM olaylar
     * için geçerli). Faz 4'ün son adımı (ayrı, riski daha yüksek): bu 3 servisin ÇAĞRI NOKTASI
     * `financeJournalPostingService.post(List&lt;Line&gt;)` yerine `preResolvedLines` alanlı bir
     * `PostingContext` + `journalPostingService.postOrWarn()`'a yönlendirilip, sonra
     * `FinanceJournalPostingService`/inline kod kaldırılacak - HENÜZ YAPILMADI (çağıran servisler
     * bugünküyle AYNI, hâlâ pathway C üzerinden postalıyor; bu blueprint'ler şimdilik SADECE
     * motorun bu olayları da doğru şekilde "geçirebildiğini" kanıtlıyor, canlı akışı henüz
     * DEĞİŞTİRMİYOR). */
    private void registerPathwayCFamily(PostingComponentFactory f) {
        blueprints.put(PostingEventType.CHECK_NOTE_ACCEPTED, List.of(f.preResolvedLines()));
        blueprints.put(PostingEventType.CHECK_NOTE_COLLECTED, List.of(f.preResolvedLines()));
        blueprints.put(PostingEventType.CHECK_NOTE_REVERSED, List.of(f.preResolvedLines()));
        blueprints.put(PostingEventType.NOTE_REDISCOUNT_POSTED, List.of(f.preResolvedLines()));
        blueprints.put(PostingEventType.NOTE_REDISCOUNT_REVERSED, List.of(f.preResolvedLines()));
        blueprints.put(PostingEventType.MEAL_TICKET_SETTLEMENT_POSTED, List.of(f.preResolvedLines()));
        blueprints.put(PostingEventType.MEAL_TICKET_SETTLEMENT_REVERSED, List.of(f.preResolvedLines()));
        // bkz. PROGRESS madde 135 [TC-DEPO-009] - StockScrapService (madde 201'de BİLİNÇLİ olarak
        // canlı bırakılan eski Fire/Zayi akışı, bkz. plan dosyası "uygulama sırasında bulunan plan
        // hatası" notu) da AYNI pathway C'yi (`financeJournalPostingService.post`) kullanıyor.
        blueprints.put(PostingEventType.STOCK_SCRAP_POSTED, List.of(f.preResolvedLines()));
        // bkz. test.md STK-05 - ConsignmentMemoService de financeJournalPostingService.post kullanır.
        for (PostingEventType consignment : List.of(PostingEventType.STOCK_VOUCHER_CONSIGNMENT_APPROVED,
                PostingEventType.STOCK_VOUCHER_CONSIGNMENT_CANCELLED, PostingEventType.SALES_INVOICE_CONSIGNMENT_SETTLED,
                PostingEventType.SALES_INVOICE_CONSIGNMENT_SETTLEMENT_CANCELLED,
                PostingEventType.PURCHASE_INVOICE_CONSIGNMENT_SETTLED,
                PostingEventType.PURCHASE_INVOICE_CONSIGNMENT_SETTLEMENT_CANCELLED)) {
            blueprints.put(consignment, List.of(f.preResolvedLines()));
        }

        // bkz. PROGRESS madde 134 FAZ C - DepreciationService#dispose/#revalue DEPRECIATION_POSTED
        // İLE AYNI şekilde HİÇBİR engine katmanından (JournalPostingService/PostingRuleEngine/
        // FinanceJournalPostingService) geçmiyor, JournalEntry'yi doğrudan inşa edip
        // `journalEntryRepository.save()` ile yazıyor - bu 2 blueprint şu an İNERT (hiçbir canlı
        // çağıran kullanmıyor), yalnızca "motor bu olayı da doğru taşıyabilir" garantisini
        // TAMAMLAMAK için eklendi (Depreciation ile TUTARLI, madde 241'in "hiçbir olayı eksik
        // bırakma" disiplini).
        blueprints.put(PostingEventType.ASSET_DISPOSAL_POSTED, List.of(f.preResolvedLines()));
        blueprints.put(PostingEventType.ASSET_REVALUATION_POSTED, List.of(f.preResolvedLines()));
    }

    /** bkz. PROGRESS madde 241 FAZ 4 - Tahsilat/Ödeme (FINANCE_PAYMENT_POSTED), 5 dallı öncelik
     * zinciri (id 19/20/21 öncelik 5, id 17/18 öncelik 10 - bkz. PostingRuleEngine "priority ASC,
     * id ASC" sıralaması). Guard cebiri: id 19 (Komisyonlu POS Tahsilat) diğer TÜM "Tahsilat"
     * dallarından ÖNCE denendiği için, id 21'in (Masraflı Banka Havale Tahsilat) guard'ı
     * account_type≠POS ile daraltılmalı (aksi halde TAHSILAT+POS+has_bank_fee=true durumunda iki
     * dal da eşleşirdi) - diğer 4 dal zaten payment_direction/has_bank_fee/account_type
     * kombinasyonuyla doğal olarak ayrık (bkz. Satış Faturası ailesindeki türetme yöntemiyle
     * TUTARLI). */
    private void registerFinancePaymentFamily(PostingComponentFactory f) {
        Predicate<PostingContext> isTahsilat = ctx -> "TAHSILAT".equals(ctx.getField("payment_direction"));
        Predicate<PostingContext> isOdeme = ctx -> "ODEME".equals(ctx.getField("payment_direction"));
        Predicate<PostingContext> isPos = ctx -> "POS".equals(ctx.getField("account_type"));
        Predicate<PostingContext> hasBankFee = ctx -> "true".equals(ctx.getField("has_bank_fee"));
        Predicate<PostingContext> noBankFee = ctx -> "false".equals(ctx.getField("has_bank_fee"));
        Predicate<PostingContext> knownCashOrBank = ctx -> {
            Object accountType = ctx.getField("account_type");
            return accountType != null && Set.of("KASA", "BANKA").contains(accountType.toString());
        };

        // Öncelik 5, id 19 - Komisyonlu POS Tahsilat.
        Predicate<PostingContext> guardKomisyonluPos = isTahsilat.and(isPos);
        // bkz. test.md FIN-01 - Komisyonlu POS/Kredi Kartı ÖDEME hiç tanımlı değildi (kasadan
        // POS/kredi kartıyla çıkan tutar hiçbir zaman yevmiyeye düşmüyordu). guardKomisyonluPos'un
        // ayna simetriği: PaymentController#computeAmounts artık ÖDEME'de net_cash_amount'ı
        // (gross+komisyon+komisyonKDV) olarak hesaplıyor, bu yüzden DEBIT toplamı (GROSS+COMM+
        // COMMVAT) CREDIT NET_CASH_AMOUNT'a (aynı toplam) eşitleniyor - dengeli.
        Predicate<PostingContext> guardKomisyonluPosOdeme = isOdeme.and(isPos);
        // Öncelik 5, id 20 - Masraflı Banka Havale Ödeme (ODEME ile guardKomisyonluPos'tan zaten ayrık).
        Predicate<PostingContext> guardMasrafliOdeme = isOdeme.and(hasBankFee);
        // Öncelik 5, id 21 - Masraflı Banka Havale Tahsilat: guardKomisyonluPos'un OLUMSUZU eklendi.
        Predicate<PostingContext> guardMasrafliTahsilat = isTahsilat.and(hasBankFee).and(isPos.negate());
        // Öncelik 10, id 17 - Nakit/Havale Tahsilat (Masrafsız).
        Predicate<PostingContext> guardMasrafsizTahsilat = isTahsilat.and(noBankFee).and(knownCashOrBank);
        // Öncelik 10, id 18 - Nakit/Havale Ödeme (Masrafsız).
        Predicate<PostingContext> guardMasrafsizOdeme = isOdeme.and(noBankFee).and(knownCashOrBank);

        blueprints.put(PostingEventType.FINANCE_PAYMENT_POSTED, List.of(
                f.guardedBy(guardKomisyonluPos, f.token("{SELECTED_CASH_ACCOUNT}", PostingSide.DEBIT, AmountBasis.NET_CASH_AMOUNT)),
                f.guardedBy(guardKomisyonluPos, f.token("{SELECTED_COMMISSION_EXPENSE_ACCOUNT}", PostingSide.DEBIT, AmountBasis.COMMISSION_AMOUNT)),
                f.guardedBy(guardKomisyonluPos, f.token("{SELECTED_COMMISSION_VAT_ACCOUNT}", PostingSide.DEBIT, AmountBasis.COMMISSION_VAT_AMOUNT)),
                f.guardedBy(guardKomisyonluPos, f.token("{PARTY_ACCOUNT}", PostingSide.CREDIT, AmountBasis.GROSS_AMOUNT)),

                f.guardedBy(guardKomisyonluPosOdeme, f.token("{PARTY_ACCOUNT}", PostingSide.DEBIT, AmountBasis.GROSS_AMOUNT)),
                f.guardedBy(guardKomisyonluPosOdeme, f.token("{SELECTED_COMMISSION_EXPENSE_ACCOUNT}", PostingSide.DEBIT, AmountBasis.COMMISSION_AMOUNT)),
                f.guardedBy(guardKomisyonluPosOdeme, f.token("{SELECTED_COMMISSION_VAT_ACCOUNT}", PostingSide.DEBIT, AmountBasis.COMMISSION_VAT_AMOUNT)),
                f.guardedBy(guardKomisyonluPosOdeme, f.token("{SELECTED_CASH_ACCOUNT}", PostingSide.CREDIT, AmountBasis.NET_CASH_AMOUNT)),

                f.guardedBy(guardMasrafliOdeme, f.token("{PARTY_ACCOUNT}", PostingSide.DEBIT, AmountBasis.GROSS_AMOUNT)),
                f.guardedBy(guardMasrafliOdeme, f.role(AccountRole.BANK_FEE_EXPENSE, PostingSide.DEBIT, AmountBasis.BANK_FEE_AMOUNT)),
                f.guardedBy(guardMasrafliOdeme, f.token("{BANK_FEE_VAT_ACCOUNT}", PostingSide.DEBIT, AmountBasis.BANK_FEE_VAT_AMOUNT)),
                f.guardedBy(guardMasrafliOdeme, f.token("{SELECTED_CASH_ACCOUNT}", PostingSide.CREDIT, AmountBasis.NET_CASH_AMOUNT)),

                f.guardedBy(guardMasrafliTahsilat, f.token("{SELECTED_CASH_ACCOUNT}", PostingSide.DEBIT, AmountBasis.NET_CASH_AMOUNT)),
                f.guardedBy(guardMasrafliTahsilat, f.role(AccountRole.BANK_FEE_EXPENSE, PostingSide.DEBIT, AmountBasis.BANK_FEE_AMOUNT)),
                f.guardedBy(guardMasrafliTahsilat, f.token("{BANK_FEE_VAT_ACCOUNT}", PostingSide.DEBIT, AmountBasis.BANK_FEE_VAT_AMOUNT)),
                f.guardedBy(guardMasrafliTahsilat, f.token("{PARTY_ACCOUNT}", PostingSide.CREDIT, AmountBasis.GROSS_AMOUNT)),

                f.guardedBy(guardMasrafsizTahsilat, f.token("{SELECTED_CASH_ACCOUNT}", PostingSide.DEBIT, AmountBasis.NET_CASH_AMOUNT)),
                f.guardedBy(guardMasrafsizTahsilat, f.token("{PARTY_ACCOUNT}", PostingSide.CREDIT, AmountBasis.GROSS_AMOUNT)),

                f.guardedBy(guardMasrafsizOdeme, f.token("{PARTY_ACCOUNT}", PostingSide.DEBIT, AmountBasis.GROSS_AMOUNT)),
                f.guardedBy(guardMasrafsizOdeme, f.token("{SELECTED_CASH_ACCOUNT}", PostingSide.CREDIT, AmountBasis.NET_CASH_AMOUNT))));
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

                f.guardedBy(guardTevkifatliPesin, f.role(AccountRole.SALES_CASH_ACCOUNT, PostingSide.DEBIT, AmountBasis.GRAND_MINUS_WITHHOLDING)),
                f.guardedBy(guardTevkifatliPesin, f.productSubAccount("600", PostingSide.CREDIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(guardTevkifatliPesin, f.vatSubAccount("391", PostingSide.CREDIT, AmountBasis.VAT_MINUS_WITHHOLDING)),

                f.guardedBy(guardIstisna, f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.DEBIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(guardIstisna, f.productSubAccount("600", PostingSide.CREDIT, AmountBasis.NET_TOTAL)),

                f.guardedBy(guardVadeli, f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)),
                f.guardedBy(guardVadeli, f.productSubAccount("600", PostingSide.CREDIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(guardVadeli, f.vatSubAccount("391", PostingSide.CREDIT, AmountBasis.VAT_TOTAL)),

                f.guardedBy(guardPesin, f.role(AccountRole.SALES_CASH_ACCOUNT, PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)),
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
                f.guardedBy(cancelPesin, f.role(AccountRole.SALES_CASH_ACCOUNT, PostingSide.CREDIT, AmountBasis.GRAND_TOTAL))));

        // bkz. Satış İadesi - koşulsuz, TEK şablon (KDV+STMM ters kaydı birlikte).
        blueprints.put(PostingEventType.SALES_RETURN_APPROVED, List.of(
                f.vatSubAccount("610", PostingSide.DEBIT, AmountBasis.NET_TOTAL),
                f.vatSubAccount("391", PostingSide.DEBIT, AmountBasis.VAT_TOTAL),
                f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL),
                f.vatSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.role(AccountRole.SALES_RETURN_COGS_REVERSAL, PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        registerPurchaseInvoiceFamily(f);
    }

    /** bkz. Alış tarafı - Satış'tan çok daha basit: PURCHASE_INVOICE_APPROVED'ın SADECE 2 dalı
     * var (Tevkifatli/Normal, öncelik 5/10), tek ayrımcı `withholding_present`. */
    private void registerPurchaseInvoiceFamily(PostingComponentFactory f) {
        Predicate<PostingContext> withholding = ctx -> "true".equals(ctx.getField("withholding_present"));

        blueprints.put(PostingEventType.PURCHASE_INVOICE_APPROVED, List.of(
                f.guardedBy(withholding, f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(withholding, f.vatSubAccount("191", PostingSide.DEBIT, AmountBasis.VAT_TOTAL)),
                f.guardedBy(withholding, f.token("{PARTY_OVERRIDE_ACCOUNT_320}", PostingSide.CREDIT, AmountBasis.GRAND_MINUS_WITHHOLDING)),
                f.guardedBy(withholding, f.role(AccountRole.PURCHASE_WITHHOLDING_VAT_PAYABLE, PostingSide.CREDIT, AmountBasis.WITHHOLDING_VAT_TOTAL)),

                f.guardedBy(withholding.negate(), f.productSubAccount("153", PostingSide.DEBIT, AmountBasis.NET_TOTAL)),
                f.guardedBy(withholding.negate(), f.vatSubAccount("191", PostingSide.DEBIT, AmountBasis.VAT_TOTAL)),
                f.guardedBy(withholding.negate(), f.token("{PARTY_OVERRIDE_ACCOUNT_320}", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL))));

        // bkz. Alış Faturası İptali - koşulsuz, TEK şablon (tevkifatlı alış da BU genel dala
        // düşer - eski motorda da ayrı bir tevkifat-iptal kuralı YOK, BİREBİR taşındı).
        blueprints.put(PostingEventType.PURCHASE_INVOICE_CANCELLED, List.of(
                f.token("{PARTY_OVERRIDE_ACCOUNT_320}", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL),
                f.productSubAccount("153", PostingSide.CREDIT, AmountBasis.NET_TOTAL),
                f.vatSubAccount("191", PostingSide.CREDIT, AmountBasis.VAT_TOTAL)));

        // bkz. Satın Alma İadesi - koşulsuz, TEK şablon.
        blueprints.put(PostingEventType.PURCHASE_RETURN_APPROVED, List.of(
                f.token("{PARTY_OVERRIDE_ACCOUNT_320}", PostingSide.DEBIT, AmountBasis.GRAND_TOTAL),
                f.vatSubAccount("153", PostingSide.CREDIT, AmountBasis.NET_TOTAL),
                f.vatSubAccount("191", PostingSide.CREDIT, AmountBasis.VAT_TOTAL)));

        registerPosReceiptFamily(f);
    }

    /** bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" - POS'un 5 ödeme bileşeni
     * (Nakit/Kredi Kartı/Yemek Çeki/Hediye Çeki/Havale), `pos_leg_method`'a göre KARŞILIKLI
     * DIŞLAYICI (PosReceiptService HER bileşen için AYRI, tek-bacaklı bir postOrWarn çağrısı
     * yapıyor - bkz. madde 133 FAZ B - tek context'te en fazla BİR yöntem olur). */
    private void registerPosReceiptFamily(PostingComponentFactory f) {
        Map<String, AccountRole> accountByMethod = Map.of(
                "NAKIT", AccountRole.POS_CASH,
                "KREDI_KARTI", AccountRole.POS_CREDIT_CARD,
                "YEMEK_CEKI", AccountRole.POS_MEAL_TICKET,
                "HEDIYE_CEKI", AccountRole.POS_GIFT_CARD,
                "HAVALE", AccountRole.POS_TRANSFER);
        List<PostingComponent> components = new java.util.ArrayList<>();
        accountByMethod.forEach((method, role) -> {
            Predicate<PostingContext> guard = ctx -> method.equals(ctx.getField("pos_leg_method"));
            components.add(f.guardedBy(guard, f.role(role, PostingSide.DEBIT, AmountBasis.GRAND_TOTAL)));
            components.add(f.guardedBy(guard, f.token("{PARTY_OVERRIDE_ACCOUNT_120}", PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)));
        });
        blueprints.put(PostingEventType.POS_RECEIPT_POSTED, List.copyOf(components));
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
                f.role(AccountRole.PROMO_GIFT_COST, PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.vatSubAccount("153", PostingSide.CREDIT, AmountBasis.COST_TOTAL)));
        blueprints.put(PostingEventType.PROMO_GIFT_COGS_CANCELLED, List.of(
                f.vatSubAccount("153", PostingSide.DEBIT, AmountBasis.COST_TOTAL),
                f.role(AccountRole.PROMO_GIFT_COST, PostingSide.CREDIT, AmountBasis.COST_TOTAL)));

        blueprints.put(PostingEventType.SPECIAL_TAX_POSTED, List.of(
                f.role(AccountRole.SPECIAL_TAX_OFFSET, PostingSide.DEBIT, AmountBasis.GRAND_TOTAL),
                f.specialTaxSubAccount("360", PostingSide.CREDIT, AmountBasis.SPECIAL_TAX_TOTAL),
                f.role(AccountRole.ACCOMMODATION_TAX_PAYABLE, PostingSide.CREDIT, AmountBasis.ACCOMMODATION_TAX_TOTAL)));
        blueprints.put(PostingEventType.SPECIAL_TAX_CANCELLED, List.of(
                f.specialTaxSubAccount("360", PostingSide.DEBIT, AmountBasis.SPECIAL_TAX_TOTAL),
                f.role(AccountRole.ACCOMMODATION_TAX_PAYABLE, PostingSide.DEBIT, AmountBasis.ACCOMMODATION_TAX_TOTAL),
                f.role(AccountRole.SPECIAL_TAX_OFFSET, PostingSide.CREDIT, AmountBasis.GRAND_TOTAL)));
    }

    /** {@code null} = bu olay tipi henüz yeni motora taşınmadı, çağıran eski motora düşmeli. */
    public List<PostingComponent> componentsFor(PostingEventType eventType) {
        return blueprints.get(eventType);
    }
}
