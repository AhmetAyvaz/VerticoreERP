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
import com.serp.service.SystemParameterService;
import com.serp.web.dto.report.BalanceSheetResponseDto;
import com.serp.web.dto.report.BalanceSheetRowDto;
import com.serp.web.dto.report.BalanceSheetSectionDto;
import com.serp.web.dto.report.LedgerLineDto;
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
 * Pasif denklik kontrolü. `/income-statement` BİLİNÇLİ olarak eski (tüm-zamanlar toplamı,
 * PHASE 6'da TAM yeniden yazılacak) basit hesaplamayı KULLANMAYA DEVAM EDER (bkz.
 * {@link #computeLegacyAllTimeBalances} - `trialBalance()`/`balanceSheet()`in YENİ satır
 * yapısından FARKLI, eski `Map&lt;String, TrialBalanceRowDto&gt;` şeklini korur) - bunu bu
 * fazda BOZMADAN bırakmak, PHASE 6'nın kendi doğru waterfall mantığıyla YENİDEN yazacağı
 * yere şimdiden yarım-doğru bir mantık fabrikalaştırmaktan (GÖREV §76) daha güvenlidir.
 */
@RestController
@RequestMapping("/api/accounting/reports")
public class AccountingReportController {

    private final JournalEntryRepository journalEntryRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final FiscalYearRepository fiscalYearRepository;
    private final SystemParameterService systemParameterService;

    public AccountingReportController(
            JournalEntryRepository journalEntryRepository,
            ChartOfAccountRepository chartOfAccountRepository,
            FiscalYearRepository fiscalYearRepository,
            SystemParameterService systemParameterService) {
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
     * anlık görüntüdür (bkz. GÖREV §34 "belirli tarih itibarıyla"). {@code detailLevel}:
     * 'OZET' (varsayılan, SINIF seviyesi satırlar - örn. "Hazır Değerler") | 'DETAYLI'
     * (ANA_HESAP seviyesi - örn. "Kasa", "Bankalar") - bkz. GÖREV §34 "Özet/Detaylı" filtresi;
     * ALT_HESAP seviyesi Bilanço'da GÖSTERİLMEZ, o Mizan/Muavin'in işidir (bilinçli tasarım
     * kararı, bkz. PROGRESS.md madde 53).
     */
    @GetMapping("/balance-sheet")
    @Transactional(readOnly = true)
    public BalanceSheetResponseDto balanceSheet(
            @RequestParam(required = false) LocalDate asOfDate, @RequestParam(defaultValue = "OZET") String detailLevel) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate effectiveAsOf = asOfDate == null ? LocalDate.now() : asOfDate;
        AccountLevel targetLevel = "DETAYLI".equalsIgnoreCase(detailLevel) ? AccountLevel.ANA_HESAP : AccountLevel.SINIF;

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
        boolean hasClosingProfitLossEntry = companyEntries.stream()
                .anyMatch(e -> e.getEntryType() == JournalEntryType.KAPANIS
                        && !e.getEntryDate().isAfter(effectiveAsOf)
                        && e.getLines().stream().anyMatch(l -> "590".equals(l.getAccountCode()) || "591".equals(l.getAccountCode())));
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
            dynamicNetResult = computeDynamicNetResult(companyEntries, accounts, fiscalStart, effectiveAsOf);
            netResultSource = "DYNAMIC_INJECTED";
        }

        BalanceSheetResponseDto response = new BalanceSheetResponseDto();
        response.setAsOfDate(effectiveAsOf);
        response.setDetailLevel(targetLevel == AccountLevel.ANA_HESAP ? "DETAYLI" : "OZET");

        List<BalanceSheetSectionDto> aktifSections = new ArrayList<>();
        BigDecimal totalAktif = BigDecimal.ZERO;
        for (var entry : List.of(
                Map.entry(FinancialStatementClass.DONEN_VARLIK, "I. Dönen Varlıklar"),
                Map.entry(FinancialStatementClass.DURAN_VARLIK, "II. Duran Varlıklar"))) {
            BalanceSheetSectionDto section = buildBalanceSheetSection(entry.getKey(), entry.getValue(), accounts, rolled, targetLevel, true);
            aktifSections.add(section);
            totalAktif = totalAktif.add(section.getSubtotal());
        }

        List<BalanceSheetSectionDto> pasifSections = new ArrayList<>();
        BigDecimal totalPasif = BigDecimal.ZERO;
        for (var entry : List.of(
                Map.entry(FinancialStatementClass.KV_YABANCI_KAYNAK, "III. Kısa Vadeli Yabancı Kaynaklar"),
                Map.entry(FinancialStatementClass.UV_YABANCI_KAYNAK, "IV. Uzun Vadeli Yabancı Kaynaklar"))) {
            BalanceSheetSectionDto section = buildBalanceSheetSection(entry.getKey(), entry.getValue(), accounts, rolled, targetLevel, false);
            pasifSections.add(section);
            totalPasif = totalPasif.add(section.getSubtotal());
        }
        BalanceSheetSectionDto ozkaynakSection =
                buildBalanceSheetSection(FinancialStatementClass.OZKAYNAK, "V. Özkaynaklar", accounts, rolled, targetLevel, false);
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
            boolean isAktif) {
        BalanceSheetSectionDto section = new BalanceSheetSectionDto();
        section.setClassCode(financialStatementClass.name());
        section.setTitle(title);
        List<BalanceSheetRowDto> rows = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (ChartOfAccount account : accounts) {
            if (account.getFinancialStatementClass() != financialStatementClass || account.getAccountLevel() != targetLevel) {
                continue;
            }
            BigDecimal[] sums = rolled.getOrDefault(account.getAccountCode(), ZERO_PAIR);
            BigDecimal amount = isAktif ? sums[0].subtract(sums[1]) : sums[1].subtract(sums[0]);
            if (amount.signum() == 0) {
                continue;
            }
            BalanceSheetRowDto row = new BalanceSheetRowDto();
            row.setAccountCode(account.getAccountCode());
            row.setAccountName(account.getAccountName());
            row.setAccountLevel(account.getAccountLevel().name());
            row.setAmount(amount);
            rows.add(row);
            subtotal = subtotal.add(amount);
        }
        rows.sort(Comparator.comparing(BalanceSheetRowDto::getAccountCode));
        section.setRows(rows);
        section.setSubtotal(subtotal);
        return section;
    }

    /** bkz. balanceSheet() `netResultSource=DYNAMIC_INJECTED` dalı - GELİR (§ Alacak-Borç) ve
     * GİDER (§ Alacak-Borç, yani gider hesabının doğal borç bakiyesi otomatik olarak NEGATİF
     * katkı üretir) tipi hesapların {@code [periodStart, asOfDate]} aralığındaki POSTED
     * hareketlerini TEK bir formülle (Alacak-Borç) toplar - bkz. sınıf içi not: gelir ve
     * gider hesapları için AYNI işaret kuralı, "geçici hesapların Gelir Özeti'ne kapatılması"
     * muhasebe geleneğiyle birebir örtüşür. Fiş satırları YALNIZCA ALT_HESAP (yaprak)
     * hesaplara yazılabildiğinden (PHASE 3 seçilebilirlik guard'ı) hiyerarşik roll-up'a
     * GEREK YOKTUR, doğrudan toplam yeterlidir. */
    private BigDecimal computeDynamicNetResult(
            List<JournalEntry> companyEntries, List<ChartOfAccount> accounts, LocalDate periodStart, LocalDate periodEnd) {
        Set<String> profitLossAccountCodes = accounts.stream()
                .filter(a -> "GELIR".equals(a.getAccountType()) || "GIDER".equals(a.getAccountType()))
                .map(ChartOfAccount::getAccountCode)
                .collect(java.util.stream.Collectors.toSet());
        BigDecimal net = BigDecimal.ZERO;
        for (JournalEntry entry : companyEntries) {
            LocalDate d = entry.getEntryDate();
            if (d.isBefore(periodStart) || d.isAfter(periodEnd)) {
                continue;
            }
            for (JournalEntryLine line : entry.getLines()) {
                if (!profitLossAccountCodes.contains(line.getAccountCode())) {
                    continue;
                }
                net = net.add(nz(line.getCredit())).subtract(nz(line.getDebit()));
            }
        }
        return net;
    }

    @GetMapping("/income-statement")
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> incomeStatement() {
        return computeLegacyAllTimeBalances().values().stream()
                .filter(row -> "GELIR".equals(row.getAccountType()) || "GIDER".equals(row.getAccountType()))
                .collect(java.util.stream.Collectors.groupingBy(
                        LegacyRow::getAccountType,
                        LinkedHashMap::new,
                        java.util.stream.Collectors.reducing(BigDecimal.ZERO, LegacyRow::getBalance, BigDecimal::add)));
    }

    @GetMapping("/ledger")
    @Transactional(readOnly = true)
    public List<LedgerLineDto> ledger(@RequestParam String accountCode) {
        Long companyId = CurrentUser.get().companyId();
        return journalEntryRepository.findAll().stream()
                .filter(e -> companyId.equals(e.getCompanyId()) && !Boolean.TRUE.equals(e.getIsDeleted()))
                // bkz. PHASE 1 (Muhasebe Altyapısı) - GÖREV §9: raporlar YALNIZCA POSTED
                // fişleri içerir; DRAFT/CANCELLED hariç tutulur.
                .filter(e -> e.getStatus() == JournalStatus.POSTED)
                .flatMap(e -> e.getLines().stream()
                        .filter(l -> accountCode.equals(l.getAccountCode()))
                        .map(l -> new LedgerLineDto(e.getEntryNumber(), e.getEntryDate(), e.getDescription(), l.getDebit(), l.getCredit())))
                .sorted(Comparator.comparing(LedgerLineDto::getEntryDate))
                .toList();
    }

    private record LegacyRow(String accountCode, String accountName, String accountType, BigDecimal balance) {
        BigDecimal getBalance() {
            return balance;
        }

        String getAccountType() {
            return accountType;
        }
    }

    /** bkz. sınıf yorumu - `/balance-sheet` ve `/income-statement`in PHASE 5/6'ya kadar
     * KULLANMAYA DEVAM ETTİĞİ, tüm-zamanlar toplamına dayanan ESKİ (madde 46/49 dönemi)
     * hesaplama - `trialBalance()`in YENİ tarih-aralıklı yapısıyla KARIŞTIRILMASIN. */
    private Map<String, LegacyRow> computeLegacyAllTimeBalances() {
        Long companyId = CurrentUser.get().companyId();
        Map<String, ChartOfAccount> accountsByCode = chartOfAccountRepository.findAll().stream()
                .filter(a -> companyId.equals(a.getCompanyId()))
                .collect(java.util.stream.Collectors.toMap(ChartOfAccount::getAccountCode, a -> a, (a, b) -> a));

        Map<String, BigDecimal[]> sums = new HashMap<>();
        for (JournalEntry entry : journalEntryRepository.findAll()) {
            if (!companyId.equals(entry.getCompanyId()) || Boolean.TRUE.equals(entry.getIsDeleted())) {
                continue;
            }
            if (entry.getStatus() != JournalStatus.POSTED) {
                continue;
            }
            for (JournalEntryLine line : entry.getLines()) {
                BigDecimal[] acc = sums.computeIfAbsent(line.getAccountCode(), k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                acc[0] = acc[0].add(nz(line.getDebit()));
                acc[1] = acc[1].add(nz(line.getCredit()));
            }
        }
        Map<String, LegacyRow> result = new LinkedHashMap<>();
        sums.forEach((code, arr) -> {
            ChartOfAccount account = accountsByCode.get(code);
            result.put(
                    code,
                    new LegacyRow(
                            code,
                            account == null ? code : account.getAccountName(),
                            account == null ? null : account.getAccountType(),
                            arr[0].subtract(arr[1])));
        });
        return result;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
