package com.serp.web;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.FinancialStatementClass;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.accounting.PostingSide;
import com.serp.domain.company.FiscalYear;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.security.CurrentUser;
import com.serp.service.ProfitLossCalculationService;
import com.serp.service.SystemParameterService;
import com.serp.web.dto.report.BalanceSheetResponseDto;
import com.serp.web.dto.report.BalanceSheetRowDto;
import com.serp.web.dto.report.BalanceSheetSectionDto;
import com.serp.web.dto.report.IncomeStatementLineDto;
import com.serp.web.dto.report.IncomeStatementResponseDto;
import com.serp.web.dto.report.JournalBookLineDto;
import com.serp.web.dto.report.JournalBookResponseDto;
import com.serp.web.dto.report.LedgerLineDto;
import com.serp.web.dto.report.LedgerResponseDto;
import com.serp.web.dto.report.TrialBalanceResponseDto;
import com.serp.web.dto.report.TrialBalanceRowDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md SS5.5 (Muhasebe Raporlari: Muavin Defter, Mizan, Bilanco,
 * Gelir Tablosu, Yevmiye Defteri). Yevmiye Defteri icin ayrica bir uc nokta
 * yok - /accounting/transactions (JournalEntryController.list) zaten
 * kronolojik fis dokumunu veriyor.
 *
 * <p>PHASE 4 (Muhasebe Altyapısı) - bkz. GÖREV bölüm 28-33: `/trial-balance` artık tarih
 * aralığı/açılış-dönem ayrımlı GERÇEK bir Mizan hesaplar (bkz. {@link #trialBalance}).
 *
 * <p>PHASE 5 (Muhasebe Altyapısı) - bkz. GÖREV §34-41: `/balance-sheet` artık
 * {@code financial_statement_class} (PHASE 1) bazlı GERÇEK bir Bilanço hesaplar (bkz.
 * {@link #balanceSheet}) - Dönen/Duran Varlık, KV/UV Yabancı Kaynak, Özkaynak hiyerarşisi,
 * 590/591 dinamik Dönem Net Kâr/Zarar enjeksiyonu (`ACCT_AUTO_PROFIT_LOSS_TRANSFER`), Aktif=
 * Pasif denklik kontrolü.
 *
 * <p>PHASE 6 (Muhasebe Altyapısı) - bkz. GÖREV §42-45: `/income-statement` artık GERÇEK bir
 * waterfall Gelir Tablosu hesaplar (bkz. {@link #incomeStatement}) - Brüt Satışlar→Net
 * Satışlar→Brüt Satış Kârı→Faaliyet Kârı→Olağan Kâr→Dönem Kârı→Dönem Net Kârı, TDHP standart
 * 60-68 SINIF kovaları, sınıflandırılamayan kalemler için artık-kalem koruması (hiçbir tutar
 * sessizce kaybolmaz). Hem bu metod hem {@link #balanceSheet}in 590/591 dinamik enjeksiyonu
 * AYNI {@link ProfitLossCalculationService}i kullanır - bu, iki raporun Dönem Net Kârı/
 * Zararı rakamının HER ZAMAN tutarlı olmasını garanti eder (bkz. PROGRESS.md madde 54
 * doğrulama bölümü).
 *
 * <p>PHASE 7 (Muhasebe Altyapısı) - `/ledger` (Muavin Defter) artık tarih aralığı, PHASE 4 ile
 * TUTARLI devir bakiyesi, her satırdan sonra running balance ve karşı hesap gösterimi ile
 * GERÇEK bir hesap dökümü döner (bkz. {@link #ledger}).
 *
 * <p>PHASE 8 (Muhasebe Altyapısı) - YENİ `/journal-book` (Yevmiye Defteri) - bkz.
 * {@link #journalBook}. Mevcut `/accounting/transactions` (`AccountingTransactionsPage.tsx`,
 * `JournalEntryController.list()`e dayanır) ile İLİŞKİSİ: o ekran DURUM'dan (DRAFT/POSTED/
 * CANCELLED) BAĞIMSIZ, sıralaması GARANTİ EDİLMEYEN, fiş-BAZINDA (satır detayı YOK) bir
 * OPERASYONEL çalışma listesidir - günlük iş akışında "tüm fişlere hızlı bakış" için
 * kullanılır, DEĞİŞTİRİLMEDİ. `/journal-book` ise GÖREV'in kastettiği YASAL anlamdaki Yevmiye
 * Defteri'dir: YALNIZCA POSTED fişler, KESİN tarih+fiş no sıralaması, SATIR bazında (fiş
 * bazında değil) döküm, ardışık bir "Yevmiye Sıra No" ile - bu ikisi FARKLI amaçlara hizmet
 * eden, BİLİNÇLİ olarak AYRI tutulan iki ekrandır.
 */
@RestController
@RequestMapping("/api/accounting/reports")
public class AccountingReportController {

    private final JournalEntryRepository journalEntryRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final FiscalYearRepository fiscalYearRepository;
    private final SystemParameterService systemParameterService;
    private final ProfitLossCalculationService profitLossCalculationService;

    public AccountingReportController(
            JournalEntryRepository journalEntryRepository,
            ChartOfAccountRepository chartOfAccountRepository,
            FiscalYearRepository fiscalYearRepository,
            SystemParameterService systemParameterService,
            ProfitLossCalculationService profitLossCalculationService) {
        this.profitLossCalculationService = profitLossCalculationService;
        this.journalEntryRepository = journalEntryRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.fiscalYearRepository = fiscalYearRepository;
        this.systemParameterService = systemParameterService;
    }

    /**
     * bkz. GÖREV bölüm 28-33 (Mizan). `startDate`/`endDate` verilmezse cari takvim yılının
     * başı/bugün varsayılır. `accountLevel` filtresi yalnızca o seviyedeki satırları GÖSTERİR
     * (roll-up hesaplaması yine TÜM ağaç üzerinden yapılır, yalnızca GÖRÜNÜM daraltılır).
     * `hideInactive`/`hideZero` - GÖREV §28 "Hareketsizleri Gizle"/"Sıfır Bakiyeleri Gizle".
     */
    @GetMapping("/trial-balance")
    @Transactional(readOnly = true)
    public TrialBalanceResponseDto trialBalance(
            @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDate,
            @RequestParam(required = false) String accountLevel,
            @RequestParam(defaultValue = "false") boolean hideInactive,
            @RequestParam(defaultValue = "false") boolean hideZero) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate effectiveEnd = endDate == null ? LocalDate.now() : endDate;
        LocalDate effectiveStart = startDate == null ? LocalDate.of(effectiveEnd.getYear(), 1, 1) : startDate;

        List<ChartOfAccount> accounts = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .toList();
        Map<String, List<ChartOfAccount>> childrenByParent = new HashMap<>();
        accounts.forEach(a -> {
            if (a.getParentCode() != null) {
                childrenByParent.computeIfAbsent(a.getParentCode(), k -> new ArrayList<>()).add(a);
            }
        });

        // bkz. GÖREV §30/§31 - açılış: seçilen başlangıç tarihinden ÖNCEKİ POSTED hareketler;
        // dönem: [başlangıç, bitiş] aralığındaki POSTED hareketler. Bu iki aralık KESİŞMEZ
        // (biri `< start`, diğeri `>= start`) - hiçbir hareket ÇİFT SAYILMAZ (bkz. GÖREV §30
        // "OPENING fişleri ile aynı hareketler ikinci kez hesaba katılamaz" - burada tarih
        // bazlı ayrık bölümleme ile YAPISAL olarak garanti edilir, ayrıca bkz. sınıf yorumu
        // "bilinçli sadeleştirme" notu için PROGRESS.md madde 52).
        Map<String, BigDecimal[]> directOpening = new HashMap<>(); // [debit, credit]
        Map<String, BigDecimal[]> directPeriod = new HashMap<>();
        for (JournalEntry entry : journalEntryRepository.findAll()) {
            if (!companyId.equals(entry.getCompanyId()) || Boolean.TRUE.equals(entry.getIsDeleted())) {
                continue;
            }
            if (entry.getStatus() != JournalStatus.POSTED) {
                continue;
            }
            LocalDate d = entry.getEntryDate();
            boolean isOpening = d.isBefore(effectiveStart);
            boolean isPeriod = !d.isBefore(effectiveStart) && !d.isAfter(effectiveEnd);
            if (!isOpening && !isPeriod) {
                continue;
            }
            Map<String, BigDecimal[]> bucket = isOpening ? directOpening : directPeriod;
            for (JournalEntryLine line : entry.getLines()) {
                BigDecimal[] acc = bucket.computeIfAbsent(line.getAccountCode(), k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                acc[0] = acc[0].add(nz(line.getDebit()));
                acc[1] = acc[1].add(nz(line.getCredit()));
            }
        }

        // bkz. GÖREV §10-13 - üst hesaplar (GRUP/SINIF/ANA_HESAP) DOĞRUDAN fiş satırı ALMAZ
        // (bkz. PHASE 3 §14 guard'ı); Mizan'da yine de TÜM alt hesaplarının TOPLAMINI
        // göstermeleri gerekir - aşağıdan yukarıya (post-order) özyinelemeli roll-up.
        Map<String, BigDecimal[]> rolledOpening = new HashMap<>();
        Map<String, BigDecimal[]> rolledPeriod = new HashMap<>();
        for (ChartOfAccount account : accounts) {
            rollUp(account.getAccountCode(), childrenByParent, directOpening, rolledOpening, new java.util.HashSet<>());
            rollUp(account.getAccountCode(), childrenByParent, directPeriod, rolledPeriod, new java.util.HashSet<>());
        }

        TrialBalanceResponseDto response = new TrialBalanceResponseDto();
        BigDecimal leafOpeningDebit = BigDecimal.ZERO;
        BigDecimal leafOpeningCredit = BigDecimal.ZERO;
        BigDecimal leafPeriodDebit = BigDecimal.ZERO;
        BigDecimal leafPeriodCredit = BigDecimal.ZERO;
        BigDecimal leafBalanceDebit = BigDecimal.ZERO;
        BigDecimal leafBalanceCredit = BigDecimal.ZERO;

        List<TrialBalanceRowDto> rows = new ArrayList<>();
        for (ChartOfAccount account : accounts) {
            if (hideInactive && !Boolean.TRUE.equals(account.getIsActive())) {
                continue;
            }
            if (accountLevel != null && !accountLevel.isBlank() && account.getAccountLevel() != null
                    && !accountLevel.equalsIgnoreCase(account.getAccountLevel().name())) {
                continue;
            }
            BigDecimal[] opening = rolledOpening.getOrDefault(account.getAccountCode(), new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal[] period = rolledPeriod.getOrDefault(account.getAccountCode(), new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal net = opening[0].subtract(opening[1]).add(period[0]).subtract(period[1]);
            if (hideZero && opening[0].signum() == 0 && opening[1].signum() == 0 && period[0].signum() == 0 && period[1].signum() == 0) {
                continue;
            }
            TrialBalanceRowDto row = new TrialBalanceRowDto();
            row.setAccountCode(account.getAccountCode());
            row.setAccountName(account.getAccountName());
            row.setAccountType(account.getAccountType());
            row.setAccountLevel(account.getAccountLevel() == null ? null : account.getAccountLevel().name());
            row.setNormalBalance(account.getNormalBalance() == null ? null : account.getNormalBalance().name());
            row.setOpeningDebit(opening[0]);
            row.setOpeningCredit(opening[1]);
            row.setPeriodDebit(period[0]);
            row.setPeriodCredit(period[1]);
            if (net.signum() >= 0) {
                row.setBalanceDebit(net);
                row.setBalanceCredit(BigDecimal.ZERO);
            } else {
                row.setBalanceDebit(BigDecimal.ZERO);
                row.setBalanceCredit(net.negate());
            }
            // bkz. GÖREV §33 - normal bakiye ile ters düşen taraf UYARI üretir (kaydı
            // GEÇERSİZ SAYMAZ).
            if (account.getNormalBalance() == PostingSide.DEBIT && net.signum() < 0) {
                row.setReverseBalanceWarning(true);
            } else if (account.getNormalBalance() == PostingSide.CREDIT && net.signum() > 0) {
                row.setReverseBalanceWarning(true);
            }
            rows.add(row);

            // bkz. GÖREV §32 - denklik yalnızca YAPRAK (ALT_HESAP) hesaplar üzerinden
            // hesaplanır; üst hesaplar zaten yaprakların TOPLAMI olduğundan tekrar eklemek
            // ÇİFT SAYIM olurdu.
            if (account.getAccountLevel() == AccountLevel.ALT_HESAP) {
                leafOpeningDebit = leafOpeningDebit.add(opening[0]);
                leafOpeningCredit = leafOpeningCredit.add(opening[1]);
                leafPeriodDebit = leafPeriodDebit.add(period[0]);
                leafPeriodCredit = leafPeriodCredit.add(period[1]);
                leafBalanceDebit = leafBalanceDebit.add(row.getBalanceDebit());
                leafBalanceCredit = leafBalanceCredit.add(row.getBalanceCredit());
            }
        }
        rows.sort(Comparator.comparing(TrialBalanceRowDto::getAccountCode));
        response.setRows(rows);
        response.setTotalOpeningDebit(leafOpeningDebit);
        response.setTotalOpeningCredit(leafOpeningCredit);
        response.setTotalPeriodDebit(leafPeriodDebit);
        response.setTotalPeriodCredit(leafPeriodCredit);
        response.setTotalBalanceDebit(leafBalanceDebit);
        response.setTotalBalanceCredit(leafBalanceCredit);
        response.setBalanced(
                leafOpeningDebit.compareTo(leafOpeningCredit) == 0
                        && leafPeriodDebit.compareTo(leafPeriodCredit) == 0
                        && leafBalanceDebit.compareTo(leafBalanceCredit) == 0);
        return response;
    }

    /** bkz. trialBalance() - bir hesabın "kendi doğrudan hareketleri" + "TÜM alt ağacının
     * roll-up toplamı"nı hesaplayıp `target` map'ine yazar (memoization: zaten hesaplanmışsa
     * tekrar hesaplamaz). `visiting` - `parent_code` gerçek bir FK olmadığından teorik olarak
     * mümkün olan döngüsel referansa karşı (bkz. ChartOfAccountController.
     * computeEffectiveActive() ile AYNI desen) sonsuz özyinelemeyi engeller. */
    private BigDecimal[] rollUp(
            String accountCode,
            Map<String, List<ChartOfAccount>> childrenByParent,
            Map<String, BigDecimal[]> direct,
            Map<String, BigDecimal[]> target,
            java.util.Set<String> visiting) {
        if (target.containsKey(accountCode)) {
            return target.get(accountCode);
        }
        if (!visiting.add(accountCode)) {
            return new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO};
        }
        BigDecimal[] own = direct.getOrDefault(accountCode, new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
        BigDecimal debit = own[0];
        BigDecimal credit = own[1];
        for (ChartOfAccount child : childrenByParent.getOrDefault(accountCode, List.of())) {
            BigDecimal[] childSum = rollUp(child.getAccountCode(), childrenByParent, direct, target, visiting);
            debit = debit.add(childSum[0]);
            credit = credit.add(childSum[1]);
        }
        BigDecimal[] result = {debit, credit};
        target.put(accountCode, result);
        return result;
    }

    private static final BigDecimal[] ZERO_PAIR = {BigDecimal.ZERO, BigDecimal.ZERO};

    /**
     * bkz. GÖREV §34-41 (Bilanço). {@code asOfDate} verilmezse bugün; Mizan'ın aksine Bilanço
     * bir ARALIK değil TEK BİR TARİH itibarıyla ("kümülatif, tarihin başından o güne kadar")
     * anlık görüntüdür (bkz. GÖREV §34 "belirli tarih itibarıyla").
     *
     * <p>bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..."
     * master prompt bölüm 15 - "Bilanço Hesap Görünürlük Filtresi": {@code detailLevel} artık
     * DÖRT değer alır - 'OZET' (SINIF seviyesi, örn. "Hazır Değerler"), 'ANA_HESAP' (Sadece
     * Ana Hesaplar, örn. "Kasa"), 'ALT_HESAP' (Sadece Detay Hesaplar, örn. "100.01.001"),
     * 'TUMU' (VARSAYILAN - Ana Hesap satırları + her birinin ALT_HESAP çocukları TEK bir
     * ağaç/accordion yapısında; bkz. {@link BalanceSheetRowDto#getChildren()}). Eski
     * 'DETAYLI' değeri geriye dönük uyumluluk için 'ANA_HESAP' ile eşdeğer kabul edilir.
     * Eski "ALT_HESAP Bilanço'da hiç gösterilmez" kararı (bkz. PROGRESS.md madde 53) bu
     * görevle BİLİNÇLİ olarak GEÇERSİZ kılındı - kullanıcı artık dilerse detay hesapları da
     * görebilir.
     */
    @GetMapping("/balance-sheet")
    @Transactional(readOnly = true)
    public BalanceSheetResponseDto balanceSheet(
            @RequestParam(required = false) LocalDate asOfDate, @RequestParam(defaultValue = "TUMU") String detailLevel) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate effectiveAsOf = asOfDate == null ? LocalDate.now() : asOfDate;
        String normalizedLevel = "DETAYLI".equalsIgnoreCase(detailLevel) ? "ANA_HESAP" : detailLevel.toUpperCase();
        AccountLevel targetLevel =
                switch (normalizedLevel) {
                    case "ANA_HESAP" -> AccountLevel.ANA_HESAP;
                    case "ALT_HESAP" -> AccountLevel.ALT_HESAP;
                    case "TUMU" -> AccountLevel.ANA_HESAP; // TUMU: Ana Hesap + kendi ALT_HESAP çocukları (bkz. buildBalanceSheetSection).
                    default -> AccountLevel.SINIF;
                };
        boolean withChildren = "TUMU".equals(normalizedLevel);

        List<ChartOfAccount> accounts = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .toList();
        Map<String, List<ChartOfAccount>> childrenByParent = new HashMap<>();
        accounts.forEach(a -> {
            if (a.getParentCode() != null) {
                childrenByParent.computeIfAbsent(a.getParentCode(), k -> new ArrayList<>()).add(a);
            }
        });

        List<JournalEntry> companyEntries = journalEntryRepository.findAll().stream()
                .filter(e -> companyId.equals(e.getCompanyId()) && !Boolean.TRUE.equals(e.getIsDeleted())
                        && e.getStatus() == JournalStatus.POSTED)
                .toList();

        // bkz. GÖREV §34 - Bilanço, seçilen tarihe kadarki (dahil) TÜM POSTED hareketlerin
        // kümülatif bakiyesidir (Mizan'ın açılış/dönem ayrımının aksine tek bir kümülatif
        // hesap yeterlidir).
        Map<String, BigDecimal[]> direct = new HashMap<>();
        for (JournalEntry entry : companyEntries) {
            if (entry.getEntryDate().isAfter(effectiveAsOf)) {
                continue;
            }
            for (JournalEntryLine line : entry.getLines()) {
                BigDecimal[] acc = direct.computeIfAbsent(line.getAccountCode(), k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                acc[0] = acc[0].add(nz(line.getDebit()));
                acc[1] = acc[1].add(nz(line.getCredit()));
            }
        }
        Map<String, BigDecimal[]> rolled = new HashMap<>();
        for (ChartOfAccount account : accounts) {
            rollUp(account.getAccountCode(), childrenByParent, direct, rolled, new HashSet<>());
        }

        // bkz. GÖREV §37-40 - 590/591 KESİN KURAL: gerçek bir POSTED KAPANIS fişi (Dönem Net
        // Kâr/Zarar aktarımı) VARSA o esas alınır (zaten `rolled`/OZKAYNAK bölümü içinde
        // doğal olarak görünür, TEKRAR eklenmez - DOUBLE COUNT YASAK). YOKSA ve
        // ACCT_AUTO_PROFIT_LOSS_TRANSFER açıksa, Gelir Tablosu net sonucu DİNAMİK olarak
        // (gerçek bir fiş OLUŞTURMADAN, yalnızca rapor satırı olarak) enjekte edilir.
        // bkz. FiscalYearClosingService (Fiscal Year kapanışı) - gerçek kapanış postaları
        // yaprak hesap "590.01"/"591.01"e yazılır (yalnızca ALT_HESAP seçilebilir, PHASE 3),
        // bu yüzden burada `startsWith` kullanılır - `equals("590")` gerçek bir kapanışı ASLA
        // YAKALAYAMAZDI (bulundu ve düzeltildi, bkz. PROGRESS.md madde 56).
        boolean hasClosingProfitLossEntry = companyEntries.stream()
                .anyMatch(e -> e.getEntryType() == JournalEntryType.KAPANIS
                        && !e.getEntryDate().isAfter(effectiveAsOf)
                        && e.getLines().stream().anyMatch(l -> l.getAccountCode().startsWith("590") || l.getAccountCode().startsWith("591")));
        boolean autoTransferEnabled = systemParameterService.getBoolean(companyId, "ACCT_AUTO_PROFIT_LOSS_TRANSFER", true);

        BigDecimal dynamicNetResult = null;
        String netResultSource = "NONE";
        if (hasClosingProfitLossEntry) {
            netResultSource = "CLOSING_ENTRY";
        } else if (autoTransferEnabled) {
            LocalDate fiscalStart = fiscalYearRepository
                    .findByCompanyIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(companyId, effectiveAsOf, effectiveAsOf)
                    .map(FiscalYear::getStartDate)
                    .orElse(LocalDate.of(effectiveAsOf.getYear(), 1, 1));
            dynamicNetResult = profitLossCalculationService.computeNetResult(companyId, fiscalStart, effectiveAsOf);
            netResultSource = "DYNAMIC_INJECTED";
        }

        BalanceSheetResponseDto response = new BalanceSheetResponseDto();
        response.setAsOfDate(effectiveAsOf);
        response.setDetailLevel(normalizedLevel);

        List<BalanceSheetSectionDto> aktifSections = new ArrayList<>();
        BigDecimal totalAktif = BigDecimal.ZERO;
        for (var entry : List.of(
                Map.entry(FinancialStatementClass.DONEN_VARLIK, "I. Dönen Varlıklar"),
                Map.entry(FinancialStatementClass.DURAN_VARLIK, "II. Duran Varlıklar"))) {
            BalanceSheetSectionDto section = buildBalanceSheetSection(entry.getKey(), entry.getValue(), accounts, rolled, targetLevel, true, withChildren, childrenByParent);
            aktifSections.add(section);
            totalAktif = totalAktif.add(section.getSubtotal());
        }

        List<BalanceSheetSectionDto> pasifSections = new ArrayList<>();
        BigDecimal totalPasif = BigDecimal.ZERO;
        for (var entry : List.of(
                Map.entry(FinancialStatementClass.KV_YABANCI_KAYNAK, "III. Kısa Vadeli Yabancı Kaynaklar"),
                Map.entry(FinancialStatementClass.UV_YABANCI_KAYNAK, "IV. Uzun Vadeli Yabancı Kaynaklar"))) {
            BalanceSheetSectionDto section = buildBalanceSheetSection(entry.getKey(), entry.getValue(), accounts, rolled, targetLevel, false, withChildren, childrenByParent);
            pasifSections.add(section);
            totalPasif = totalPasif.add(section.getSubtotal());
        }
        BalanceSheetSectionDto ozkaynakSection =
                buildBalanceSheetSection(FinancialStatementClass.OZKAYNAK, "V. Özkaynaklar", accounts, rolled, targetLevel, false, withChildren, childrenByParent);
        if ("DYNAMIC_INJECTED".equals(netResultSource) && dynamicNetResult != null && dynamicNetResult.signum() != 0) {
            BalanceSheetRowDto syntheticRow = new BalanceSheetRowDto();
            boolean profit = dynamicNetResult.signum() >= 0;
            syntheticRow.setAccountCode(profit ? "590" : "591");
            syntheticRow.setAccountName(profit ? "Dönem Net Kârı (Dinamik)" : "Dönem Net Zararı (Dinamik)");
            syntheticRow.setAccountLevel(targetLevel.name());
            syntheticRow.setAmount(dynamicNetResult);
            syntheticRow.setSynthetic(true);
            ozkaynakSection.getRows().add(syntheticRow);
            ozkaynakSection.setSubtotal(ozkaynakSection.getSubtotal().add(dynamicNetResult));
        }
        pasifSections.add(ozkaynakSection);
        totalPasif = totalPasif.add(ozkaynakSection.getSubtotal());

        response.setAktifSections(aktifSections);
        response.setPasifSections(pasifSections);
        response.setTotalAktif(totalAktif);
        response.setTotalPasif(totalPasif);
        response.setBalanced(totalAktif.compareTo(totalPasif) == 0);
        response.setDifference(totalAktif.subtract(totalPasif));
        response.setNetResultSource(netResultSource);
        response.setNetResultAmount(dynamicNetResult);
        return response;
    }

    /** bkz. balanceSheet() - bir {@link FinancialStatementClass} için TEK bir Bilanço
     * bölümü kurar. `isAktif` true ise satır tutarı Borç-Alacak, false ise Alacak-Borç ile
     * hesaplanır (GÖREV §36) - bu TEK işaret kuralı, düzenleyici/contra hesapların (örn. 610
     * Satıştan İadeler - GELİR tipinde ama borç bakiyeli) özel bir istisna KODU YAZMADAN
     * otomatik olarak NEGATİF görünmesini sağlar (kendi ters bakiyesi zaten negatif katkı
     * üretir). Sıfır bakiyeli satırlar (hesap tanımlı ama hiç hareket görmemiş) GÖSTERİLMEZ.
     */
    private BalanceSheetSectionDto buildBalanceSheetSection(
            FinancialStatementClass financialStatementClass,
            String title,
            List<ChartOfAccount> accounts,
            Map<String, BigDecimal[]> rolled,
            AccountLevel targetLevel,
            boolean isAktif,
            boolean withChildren,
            Map<String, List<ChartOfAccount>> childrenByParent) {
        BalanceSheetSectionDto section = new BalanceSheetSectionDto();
        section.setClassCode(financialStatementClass.name());
        section.setTitle(title);
        List<BalanceSheetRowDto> rows = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (ChartOfAccount account : accounts) {
            if (account.getFinancialStatementClass() != financialStatementClass || account.getAccountLevel() != targetLevel) {
                continue;
            }
            List<BalanceSheetRowDto> children = List.of();
            BigDecimal amount;
            if (withChildren) {
                // bkz. GÖREV bölüm 15 "Rounding Rule" - Ana Hesap toplamı, kendi rolled
                // bakiyesinden DEĞİL, ALT_HESAP çocuklarının YUVARLANMIŞ (2 ondalık) tutarlarının
                // toplamından TÜRETİLİR - böylece ekranda görünen Ana Hesap satırı HER ZAMAN
                // altındaki detay satırlarıyla BİREBİR toplanır (Mizan/Bilanço denkliği korunur).
                children = buildAltHesapChildren(account.getAccountCode(), childrenByParent, rolled, isAktif);
                amount = children.stream().map(BalanceSheetRowDto::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            } else {
                BigDecimal[] sums = rolled.getOrDefault(account.getAccountCode(), ZERO_PAIR);
                amount = isAktif ? sums[0].subtract(sums[1]) : sums[1].subtract(sums[0]);
                amount = amount.setScale(2, java.math.RoundingMode.HALF_UP);
            }
            if (amount.signum() == 0 && children.isEmpty()) {
                continue;
            }
            BalanceSheetRowDto row = new BalanceSheetRowDto();
            row.setAccountCode(account.getAccountCode());
            row.setAccountName(account.getAccountName());
            row.setAccountLevel(account.getAccountLevel().name());
            row.setAmount(amount);
            row.setChildren(children);
            rows.add(row);
            subtotal = subtotal.add(amount);
        }
        rows.sort(Comparator.comparing(BalanceSheetRowDto::getAccountCode));
        section.setRows(rows);
        section.setSubtotal(subtotal);
        return section;
    }

    /** bkz. buildBalanceSheetSection - "TUMU" (Ana + Alt Hesap ağaç) modunda bir Ana Hesap'ın
     * ALT_HESAP çocuklarını, her biri KENDİ (2 ondalığa yuvarlanmış) tutarıyla döner; sıfır
     * bakiyeli çocuklar (o alt hesap hiç hareket görmemiş) GÖSTERİLMEZ - bkz.
     * buildBalanceSheetSection'daki AYNI "sıfır satır gösterilmez" ilkesi. */
    private List<BalanceSheetRowDto> buildAltHesapChildren(
            String parentCode, Map<String, List<ChartOfAccount>> childrenByParent, Map<String, BigDecimal[]> rolled, boolean isAktif) {
        List<ChartOfAccount> children = childrenByParent.getOrDefault(parentCode, List.of());
        List<BalanceSheetRowDto> rows = new ArrayList<>();
        for (ChartOfAccount child : children) {
            if (child.getAccountLevel() != AccountLevel.ALT_HESAP) {
                continue;
            }
            BigDecimal[] sums = rolled.getOrDefault(child.getAccountCode(), ZERO_PAIR);
            BigDecimal amount = (isAktif ? sums[0].subtract(sums[1]) : sums[1].subtract(sums[0])).setScale(2, java.math.RoundingMode.HALF_UP);
            if (amount.signum() == 0) {
                continue;
            }
            BalanceSheetRowDto row = new BalanceSheetRowDto();
            row.setAccountCode(child.getAccountCode());
            row.setAccountName(child.getAccountName());
            row.setAccountLevel(AccountLevel.ALT_HESAP.name());
            row.setAmount(amount);
            rows.add(row);
        }
        rows.sort(Comparator.comparing(BalanceSheetRowDto::getAccountCode));
        return rows;
    }

    /** bkz. balanceSheet() `netResultSource=DYNAMIC_INJECTED` dalı VE incomeStatement() - GELİR/
     * GİDER tipi hesapların {@code [periodStart, periodEnd]} aralığındaki POSTED hareketlerini
     * HESAP BAZINDA (accountCode -> net) TEK bir formülle (Alacak-Borç) toplar - gelir ve gider
     * hesapları için AYNI işaret kuralı, "geçici hesapların Gelir Özeti'ne kapatılması"
     * muhasebe geleneğiyle birebir örtüşür (bir gider hesabının doğal borç bakiyesi bu
     * formülle OTOMATİK olarak NEGATİF katkı üretir). PHASE 6 (Muhasebe Altyapısı) - bu
     * hesaplama PHASE 5'in Bilanço 590/591 dinamik enjeksiyonu İLE incomeStatement()'ın
     * waterfall'ının AYNI temel veriyi kullanmasını garanti eden TEK KAYNAK olduğundan
     * (ve daha sonra Fiscal Year kapanışının da AYNI hesaplamaya ihtiyaç duyması üzerine)
     * bağımsız bir servise ({@link com.serp.service.ProfitLossCalculationService}) taşındı -
     * bkz. o sınıfın javadoc'u (KAPANIS fişlerinin bu hesaplamaya NEDEN dahil edilmediği dahil).
     *
     * <p>bkz. GÖREV §42-45 (Gelir Tablosu waterfall). PHASE 4/5'in aksine bu her zaman
     * bir ARALIK raporudur (Bilanço'nun aksine "belirli tarih itibarıyla" değil - Gelir
     * Tablosu doğası gereği bir DÖNEMİN faaliyet sonucudur); `startDate`/`endDate`
     * verilmezse Mizan ile TUTARLI olarak cari takvim yılı başı/bugün varsayılır.
     *
     * <p>Satır kalemleri, hesabın KENDİ account_code'unun TDHP standart 2 haneli SINIF
     * önekine göre (örn. "600.01" → "60") sabit bir waterfall kovasına atanır -
     * {@link com.serp.domain.accounting.ChartOfAccount#getParentCode} hiyerarşisine
     * BAKILMAZ (bilinçli tasarım: mevcut geliştirme verisinde 610 "Satıştan İadeler" hesabı
     * 61 yerine 60 SINIF'ının altına tanımlı - hiyerarşiye güvenmek yanlış kovaya düşürürdü;
     * kodun KENDİSİ TDHP standardını doğrudan uygular, veri kalitesinden BAĞIMSIZDIR - bkz.
     * PROGRESS.md madde 54 kapsam notu). Tanınmayan bir önek (örn. Grup 7 - bu projenin
     * `defaultAccountTypeFor()`ta sadeleştirilmiş "Giderler" grubu, gerçek TDHP 7/A maliyet
     * hesaplarından FARKLI) ile GRUP 6'nın bilinen 60-68 dışındaki (örn. 69) herhangi bir
     * hesabı "Diğer Gelir/Gider Kalemleri (Sınıflandırılmamış)" artık-kalemine düşer -
     * HİÇBİR tutar sessizce KAYBOLMAZ (GÖREV §76).
     */
    @GetMapping("/income-statement")
    @Transactional(readOnly = true)
    public IncomeStatementResponseDto incomeStatement(
            @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDate,
            @RequestParam(defaultValue = "true") boolean hideZero) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate effectiveEnd = endDate == null ? LocalDate.now() : endDate;
        LocalDate effectiveStart = startDate == null ? LocalDate.of(effectiveEnd.getYear(), 1, 1) : startDate;

        Map<String, BigDecimal> accountNet = profitLossCalculationService.computeAccountNetSums(companyId, effectiveStart, effectiveEnd);

        Map<String, BigDecimal> bucketNet = new LinkedHashMap<>();
        for (String bucketCode : INCOME_STATEMENT_BUCKET_LABELS.keySet()) {
            bucketNet.put(bucketCode, BigDecimal.ZERO);
        }
        BigDecimal grandTotal = BigDecimal.ZERO;
        BigDecimal classifiedTotal = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> e : accountNet.entrySet()) {
            grandTotal = grandTotal.add(e.getValue());
            String bucket = e.getKey().startsWith("7")
                    ? "7"
                    : (e.getKey().length() >= 2 ? e.getKey().substring(0, 2) : e.getKey());
            if (bucketNet.containsKey(bucket)) {
                bucketNet.merge(bucket, e.getValue(), BigDecimal::add);
                classifiedTotal = classifiedTotal.add(e.getValue());
            }
        }
        BigDecimal residual = grandTotal.subtract(classifiedTotal);

        List<IncomeStatementLineDto> lines = new ArrayList<>();
        BigDecimal running = BigDecimal.ZERO;
        for (String bucketCode : List.of("60", "61", "62")) {
            running = appendBucketLine(lines, bucketCode, bucketNet, hideZero, running);
        }
        running = appendSubtotal(lines, "Brüt Satış Kârı veya Zararı", running);
        running = appendBucketLine(lines, "63", bucketNet, hideZero, running);
        BigDecimal grup7 = bucketNet.getOrDefault("7", BigDecimal.ZERO);
        if (!hideZero || grup7.signum() != 0) {
            IncomeStatementLineDto row = new IncomeStatementLineDto();
            row.setCode("7");
            row.setLabel("Diğer Giderler (Grup 7)");
            row.setAmount(grup7.negate());
            lines.add(row);
        }
        running = running.add(grup7);
        running = appendSubtotal(lines, "Faaliyet Kârı veya Zararı", running);
        for (String bucketCode : List.of("64", "65", "66")) {
            running = appendBucketLine(lines, bucketCode, bucketNet, hideZero, running);
        }
        running = appendSubtotal(lines, "Olağan Kâr veya Zarar", running);
        for (String bucketCode : List.of("67", "68")) {
            running = appendBucketLine(lines, bucketCode, bucketNet, hideZero, running);
        }
        running = appendSubtotal(lines, "Dönem Kârı veya Zararı", running);
        if (!hideZero || residual.signum() != 0) {
            IncomeStatementLineDto row = new IncomeStatementLineDto();
            row.setCode(null);
            row.setLabel("Diğer Gelir/Gider Kalemleri (Sınıflandırılmamış)");
            row.setAmount(residual);
            lines.add(row);
            running = running.add(residual);
        }
        // bkz. sınıf yorumu - bu projede henüz vergi karşılığı (691) hesaplaması YOK, bu
        // yüzden Dönem Net Kârı = Dönem Kârı (+ artık kalemi) ile AYNIDIR (bilinçli kapsam
        // sınırı, bkz. PROGRESS.md madde 54).
        appendSubtotal(lines, "Dönem Net Kârı veya Zararı", running);

        IncomeStatementResponseDto response = new IncomeStatementResponseDto();
        response.setStartDate(effectiveStart);
        response.setEndDate(effectiveEnd);
        response.setLines(lines);
        response.setNetResult(running);
        return response;
    }

    private static final Map<String, String> INCOME_STATEMENT_BUCKET_LABELS = new LinkedHashMap<>();

    static {
        INCOME_STATEMENT_BUCKET_LABELS.put("60", "Brüt Satışlar");
        INCOME_STATEMENT_BUCKET_LABELS.put("61", "Satış İndirimleri (-)");
        INCOME_STATEMENT_BUCKET_LABELS.put("62", "Satışların Maliyeti (-)");
        INCOME_STATEMENT_BUCKET_LABELS.put("63", "Faaliyet Giderleri (-)");
        INCOME_STATEMENT_BUCKET_LABELS.put("64", "Diğer Faaliyetlerden Olağan Gelir ve Kârlar");
        INCOME_STATEMENT_BUCKET_LABELS.put("65", "Diğer Faaliyetlerden Olağan Gider ve Zararlar (-)");
        INCOME_STATEMENT_BUCKET_LABELS.put("66", "Finansman Giderleri (-)");
        INCOME_STATEMENT_BUCKET_LABELS.put("67", "Olağandışı Gelir ve Kârlar");
        INCOME_STATEMENT_BUCKET_LABELS.put("68", "Olağandışı Gider ve Zararlar (-)");
    }

    /** bkz. incomeStatement() - GÖREV'in standart TDHP kovalarından (60-68) BİRİNİ satıra
     * ekler. Gelir-nitelikli kovalar (60/64/67) OLDUĞU GİBİ (Alacak-Borç net'i, pozitif=gelir)
     * eklenir/toplanır; gider-nitelikli kovalar (61/62/63/65/66/68) EKRANDA pozitif büyüklük
     * olarak (negate) gösterilir ama running toplamdan DÜŞÜLÜR (gerçek matbu Gelir Tablosu
     * formatı - "(-)" etiketli satırlar pozitif görünür, formül onları çıkarır). */
    private BigDecimal appendBucketLine(
            List<IncomeStatementLineDto> lines, String code, Map<String, BigDecimal> bucketNet, boolean hideZero, BigDecimal running) {
        BigDecimal net = bucketNet.getOrDefault(code, BigDecimal.ZERO);
        boolean isExpenseBucket = INCOME_STATEMENT_EXPENSE_BUCKETS.contains(code);
        if (hideZero && net.signum() == 0) {
            return running;
        }
        IncomeStatementLineDto row = new IncomeStatementLineDto();
        row.setCode(code);
        row.setLabel(INCOME_STATEMENT_BUCKET_LABELS.get(code));
        row.setAmount(isExpenseBucket ? net.negate() : net);
        lines.add(row);
        return running.add(net);
    }

    private BigDecimal appendSubtotal(List<IncomeStatementLineDto> lines, String label, BigDecimal running) {
        IncomeStatementLineDto row = new IncomeStatementLineDto();
        row.setLabel(label);
        row.setAmount(running);
        row.setSubtotal(true);
        lines.add(row);
        return running;
    }

    private static final Set<String> INCOME_STATEMENT_EXPENSE_BUCKETS = Set.of("61", "62", "63", "65", "66", "68");

    /**
     * bkz. GÖREV bölümü (Muavin Defter / General Ledger). PHASE 7 (Muhasebe Altyapısı) - eski
     * sürüm yalnızca `accountCode` filtresiyle ham bir satır listesi döndürüyordu (tarih
     * aralığı, devir bakiyesi, running balance, karşı hesap gösterimi YOKTU) - TAM yeniden
     * yazıldı: `startDate`/`endDate` verilmezse Mizan/Gelir Tablosu ile TUTARLI olarak cari
     * takvim yılı başı/bugün varsayılır; devir bakiyesi PHASE 4'ün açılış/dönem ayrık
     * bölümleme mantığıyla AYNI (`entryDate < startDate` = devir); her satırdan SONRA
     * kümülatif running balance (`balanceDebit`/`balanceCredit`) hesaplanır; karşı hesap -
     * fiş tam 2 satırlıysa DİĞER satırın hesabı, 2'den fazla satırlıysa "Muhtelif" (GÖREV'in
     * standart Muavin sunumu).
     */
    /**
     * bkz. GÖREV bölümü (Yevmiye Defteri / Journal Book) ve sınıf yorumu (PHASE 8 -
     * `/accounting/transactions` ile ilişki notu). `startDate`/`endDate` verilmezse Mizan/
     * Gelir Tablosu ile TUTARLI olarak cari takvim yılı başı/bugün varsayılır. Yalnızca
     * POSTED fişler dahil edilir (GÖREV §9 - raporlar YALNIZCA kesinleşmiş kayıtları
     * içerir). Sıralama {@code entryDate} sonra {@code entryNumber} (fiş içinde satır EKLENİŞ
     * sırası korunur, {@code JournalEntry.lines} JPA tarafından sıralı bir liste olarak
     * yönetilir). bkz. PROGRESS madde 115 - yevmiye numarası artık Numaratör Yönetimi'nden
     * geldiğinden (kullanıcı formatı değiştirebilir) `entryNumber` LEKSİKOGRAFİK sıralaması
     * artık güvenli DEĞİLDİR; ikincil sıra anahtarı FORMAT-BAĞIMSIZ, monoton `id` alanına
     * çevrildi (fiş oluşturma sırası = numara sırası).
     */
    @GetMapping("/journal-book")
    @Transactional(readOnly = true)
    public JournalBookResponseDto journalBook(
            @RequestParam(required = false) LocalDate startDate, @RequestParam(required = false) LocalDate endDate) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate effectiveEnd = endDate == null ? LocalDate.now() : endDate;
        LocalDate effectiveStart = startDate == null ? LocalDate.of(effectiveEnd.getYear(), 1, 1) : startDate;

        Map<String, ChartOfAccount> accountsByCode = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(ChartOfAccount::getAccountCode, a -> a, (a, b) -> a));

        List<JournalEntry> entries = journalEntryRepository.findAll().stream()
                .filter(e -> companyId.equals(e.getCompanyId()) && !Boolean.TRUE.equals(e.getIsDeleted()))
                .filter(e -> e.getStatus() == JournalStatus.POSTED)
                .filter(e -> !e.getEntryDate().isBefore(effectiveStart) && !e.getEntryDate().isAfter(effectiveEnd))
                // bkz. PROGRESS madde 115 - format-bağımsız ikincil sıra: monoton id.
                .sorted(Comparator.comparing(JournalEntry::getEntryDate).thenComparing(JournalEntry::getId))
                .toList();

        List<JournalBookLineDto> lines = new ArrayList<>();
        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        long sequenceNo = 0;
        for (JournalEntry entry : entries) {
            for (JournalEntryLine line : entry.getLines()) {
                sequenceNo++;
                ChartOfAccount account = accountsByCode.get(line.getAccountCode());
                JournalBookLineDto dto = new JournalBookLineDto();
                dto.setSequenceNo(sequenceNo);
                dto.setEntryNumber(entry.getEntryNumber());
                dto.setEntryDate(entry.getEntryDate());
                dto.setEntryType(entry.getEntryType() == null ? null : entry.getEntryType().name());
                dto.setDescription(entry.getDescription());
                dto.setAccountCode(line.getAccountCode());
                dto.setAccountName(account == null ? line.getAccountCode() : account.getAccountName());
                dto.setDebit(nz(line.getDebit()));
                dto.setCredit(nz(line.getCredit()));
                lines.add(dto);
                totalDebit = totalDebit.add(nz(line.getDebit()));
                totalCredit = totalCredit.add(nz(line.getCredit()));
            }
        }

        JournalBookResponseDto response = new JournalBookResponseDto();
        response.setStartDate(effectiveStart);
        response.setEndDate(effectiveEnd);
        response.setLines(lines);
        response.setTotalDebit(totalDebit);
        response.setTotalCredit(totalCredit);
        response.setBalanced(totalDebit.compareTo(totalCredit) == 0);
        return response;
    }

    @GetMapping("/ledger")
    @Transactional(readOnly = true)
    public LedgerResponseDto ledger(
            @RequestParam String accountCode,
            @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDate,
            // bkz. AUDIT_REPORT.md bulgu 3.2 - "Gerçek, Tam ve Cari-Bazlı Bir Muavin Defter/
            // Cari Ekstre Görünümü Şu An Hiçbir Ekrandan Üretilemiyor": JournalEntryLine.partyId/
            // partyType ZATEN dolu yazılıyordu (bkz. FinanceJournalPostingService) ama bu uç nokta
            // hiç filtrelemiyordu - "120.01"deki TÜM müşteriler karışık görünüyordu. Artık
            // opsiyonel partyId(+partyType) ile TEK bir carinin GERÇEK, tam ekstresi çekilebilir.
            @RequestParam(required = false) Long partyId,
            @RequestParam(required = false) String partyType) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate effectiveEnd = endDate == null ? LocalDate.now() : endDate;
        LocalDate effectiveStart = startDate == null ? LocalDate.of(effectiveEnd.getYear(), 1, 1) : startDate;

        Map<String, ChartOfAccount> accountsByCode = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(ChartOfAccount::getAccountCode, a -> a, (a, b) -> a));
        ChartOfAccount account = accountsByCode.get(accountCode);

        record MatchedLine(JournalEntry entry, JournalEntryLine line) {}
        List<MatchedLine> matched = journalEntryRepository.findAll().stream()
                .filter(e -> companyId.equals(e.getCompanyId()) && !Boolean.TRUE.equals(e.getIsDeleted()))
                // bkz. PHASE 1 (Muhasebe Altyapısı) - GÖREV §9: raporlar YALNIZCA POSTED
                // fişleri içerir; DRAFT/CANCELLED hariç tutulur.
                .filter(e -> e.getStatus() == JournalStatus.POSTED)
                .flatMap(e -> e.getLines().stream()
                        .filter(l -> accountCode.equals(l.getAccountCode()))
                        .filter(l -> partyId == null || partyId.equals(l.getPartyId()))
                        .filter(l -> partyType == null || partyType.equals(l.getPartyType() == null ? null : l.getPartyType().name()))
                        .map(l -> new MatchedLine(e, l)))
                .toList();

        BigDecimal openingDebit = BigDecimal.ZERO;
        BigDecimal openingCredit = BigDecimal.ZERO;
        for (MatchedLine m : matched) {
            if (m.entry().getEntryDate().isBefore(effectiveStart)) {
                openingDebit = openingDebit.add(nz(m.line().getDebit()));
                openingCredit = openingCredit.add(nz(m.line().getCredit()));
            }
        }

        List<MatchedLine> periodMatches = matched.stream()
                .filter(m -> !m.entry().getEntryDate().isBefore(effectiveStart) && !m.entry().getEntryDate().isAfter(effectiveEnd))
                .sorted(Comparator.<MatchedLine, LocalDate>comparing(m -> m.entry().getEntryDate())
                        .thenComparing(m -> m.entry().getEntryNumber()))
                .toList();

        BigDecimal running = openingDebit.subtract(openingCredit);
        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        List<LedgerLineDto> lines = new ArrayList<>();
        for (MatchedLine m : periodMatches) {
            JournalEntry entry = m.entry();
            JournalEntryLine line = m.line();
            running = running.add(nz(line.getDebit())).subtract(nz(line.getCredit()));
            totalDebit = totalDebit.add(nz(line.getDebit()));
            totalCredit = totalCredit.add(nz(line.getCredit()));

            LedgerLineDto dto = new LedgerLineDto();
            dto.setEntryNumber(entry.getEntryNumber());
            dto.setEntryDate(entry.getEntryDate());
            dto.setEntryType(entry.getEntryType() == null ? null : entry.getEntryType().name());
            dto.setDescription(entry.getDescription());
            dto.setDocumentType(line.getDocumentType() == null ? null : line.getDocumentType().name());
            dto.setDocumentNumber(line.getDocumentNumber());
            dto.setDebit(nz(line.getDebit()));
            dto.setCredit(nz(line.getCredit()));
            dto.setCounterAccount(counterAccountLabel(entry, line, accountsByCode));
            if (running.signum() >= 0) {
                dto.setBalanceDebit(running);
                dto.setBalanceCredit(BigDecimal.ZERO);
            } else {
                dto.setBalanceDebit(BigDecimal.ZERO);
                dto.setBalanceCredit(running.negate());
            }
            lines.add(dto);
        }

        LedgerResponseDto response = new LedgerResponseDto();
        response.setAccountCode(accountCode);
        response.setAccountName(account == null ? accountCode : account.getAccountName());
        response.setNormalBalance(account == null || account.getNormalBalance() == null ? null : account.getNormalBalance().name());
        response.setStartDate(effectiveStart);
        response.setEndDate(effectiveEnd);
        if (openingDebit.subtract(openingCredit).signum() >= 0) {
            response.setOpeningDebit(openingDebit.subtract(openingCredit));
            response.setOpeningCredit(BigDecimal.ZERO);
        } else {
            response.setOpeningDebit(BigDecimal.ZERO);
            response.setOpeningCredit(openingCredit.subtract(openingDebit));
        }
        response.setLines(lines);
        response.setTotalDebit(totalDebit);
        response.setTotalCredit(totalCredit);
        if (running.signum() >= 0) {
            response.setClosingDebit(running);
            response.setClosingCredit(BigDecimal.ZERO);
        } else {
            response.setClosingDebit(BigDecimal.ZERO);
            response.setClosingCredit(running.negate());
        }
        return response;
    }

    /** bkz. ledger() - GÖREV'in "karşı hesap" gösterimi: fiş TAM 2 satırlıysa (en yaygın,
     * basit fiş biçimi) DİĞER satırın hesap kodu+adı doğrudan gösterilir; 2'den fazla
     * satırlı (çok kalemli/karma) bir fişte tek bir "karşı hesap" belirsiz olduğundan
     * muhasebe geleneğindeki standart "Muhtelif" etiketi kullanılır. */
    private String counterAccountLabel(JournalEntry entry, JournalEntryLine currentLine, Map<String, ChartOfAccount> accountsByCode) {
        List<JournalEntryLine> others = entry.getLines().stream().filter(l -> l != currentLine).toList();
        if (entry.getLines().size() != 2 || others.size() != 1) {
            return "Muhtelif";
        }
        JournalEntryLine other = others.get(0);
        ChartOfAccount otherAccount = accountsByCode.get(other.getAccountCode());
        return other.getAccountCode() + (otherAccount == null ? "" : " - " + otherAccount.getAccountName());
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
