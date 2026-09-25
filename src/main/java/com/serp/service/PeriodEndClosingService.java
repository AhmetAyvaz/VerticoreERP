package com.serp.service;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.accounting.PeriodEndClosing;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.JournalEntryLineRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PeriodEndClosingRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - Dönem Sonu Maliyet Aktarımı ve 7/A → 7/B
 * kapatma motoru.
 * <ul>
 *   <li><b>REFLECTION (7/A yansıtma):</b> dönem içi 71x-77x gider hesapları, 751/761/771...
 *       yansıtma hesapları üzerinden 630/631/632 faaliyet gideri sonuç hesaplarına aktarılır
 *       (bu projede 7/A = yalnız 770 → 771 → 632). Fiş: 632.01 borç / 771.01 alacak / 771.01
 *       borç / 77x.yy alacak (yansıtma washout).</li>
 *   <li><b>RESULT_TRANSFER:</b> dönem sonu tüm GELİR/GİDER hesapları 690'a kapatılır; 690 →
 *       (691 kurumlar vergisi karşılığı) → 692 Dönem Net Kârı/Zararı.</li>
 * </ul>
 * Her koşu geri alınabilir (ters kayıt). Yıl sonu kesin kapanış {@link FiscalYearClosingService}.
 */
@Service
public class PeriodEndClosingService {

    private final PeriodEndClosingRepository closingRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final JournalEntryLineRepository journalEntryLineRepository;
    private final AccountingPeriodLockService accountingPeriodLockService;
    private final SystemParameterService systemParameterService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final ResilientJournalNumberService resilientJournalNumberService;
    private final FiscalYearClosingService fiscalYearClosingService;

    private final AccountRoleService accountRoleService;

    public PeriodEndClosingService(
            PeriodEndClosingRepository closingRepository,
            ChartOfAccountRepository chartOfAccountRepository,
            JournalEntryRepository journalEntryRepository,
            JournalEntryLineRepository journalEntryLineRepository,
            AccountingPeriodLockService accountingPeriodLockService,
            SystemParameterService systemParameterService,
            DocumentNumberGenerator documentNumberGenerator,
            ResilientJournalNumberService resilientJournalNumberService,
            FiscalYearClosingService fiscalYearClosingService, AccountRoleService accountRoleService) {
        this.accountRoleService = accountRoleService;
        this.closingRepository = closingRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.journalEntryLineRepository = journalEntryLineRepository;
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.systemParameterService = systemParameterService;
        this.documentNumberGenerator = documentNumberGenerator;
        this.resilientJournalNumberService = resilientJournalNumberService;
        this.fiscalYearClosingService = fiscalYearClosingService;
    }

    public List<PeriodEndClosing> list(Long companyId) {
        return closingRepository.findByCompanyIdOrderByPeriodYearDescPeriodMonthDescIdDesc(companyId);
    }

    /** Önizleme: bir dönemin 7/A gider hesap bakiyeleri + toplam. */
    public Map<String, BigDecimal> reflectionPreview(Long companyId, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        Map<String, BigDecimal> byAccount = new LinkedHashMap<>();
        for (Object[] row : journalEntryLineRepository.periodTotalsByPrefix(companyId, "77", ym.atDay(1), ym.atEndOfMonth())) {
            String acc = (String) row[0];
            BigDecimal net = ((BigDecimal) row[1]).subtract((BigDecimal) row[2]); // borç - alacak
            // 771 (yansıtma) hesaplarını hariç tut; yalnız gerçek 77x gider alt hesapları
            if (acc.startsWith("771") || net.signum() <= 0) {
                continue;
            }
            byAccount.put(acc, net.setScale(2, RoundingMode.HALF_UP));
        }
        return byAccount;
    }

    @Transactional
    public PeriodEndClosing reflect(Long companyId, int year, int month, Long userId) {
        closingRepository.findByCompanyIdAndPeriodYearAndPeriodMonthAndKindAndStatus(companyId, year, month, "REFLECTION", "POSTED")
                .ifPresent(c -> { throw new BusinessRuleViolationException(year + "-" + month + " dönemi için yansıtma fişi zaten var."); });
        Map<String, BigDecimal> byAccount = reflectionPreview(companyId, year, month);
        if (byAccount.isEmpty()) {
            throw new BusinessRuleViolationException("Bu dönemde yansıtılacak 7/A gider bakiyesi yok.");
        }
        BigDecimal total = byAccount.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate entryDate = YearMonth.of(year, month).atEndOfMonth();
        accountingPeriodLockService.assertNotLocked(companyId, entryDate);

        List<JournalEntryLine> lines = new ArrayList<>();
        String expense632 = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.EXPENSE_REFLECTION_632);
        String reflection771 = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.EXPENSE_REFLECTION_771);
        lines.add(line(expense632, total, true, "Dönem gideri sonuç hesabına"));
        lines.add(line(reflection771, total, false, "Yansıtma"));
        lines.add(line(reflection771, total, true, "Yansıtma kapama"));
        byAccount.forEach((acc, amt) -> lines.add(line(acc, amt, false, "7/A kapama")));

        JournalEntry entry = buildEntry(companyId, entryDate, userId,
                "Dönem Sonu Gider Yansıtma (" + year + "/" + String.format("%02d", month) + ")", lines);
        JournalEntry saved = journalEntryRepository.save(entry);

        return recordClosing(companyId, year, month, "REFLECTION", saved.getId(), total, userId);
    }

    /** Dönem sonu sonuç aktarımı: tüm GELİR/GİDER hesapları → 690 → (691) → 692. */
    @Transactional
    public PeriodEndClosing transferResult(Long companyId, int year, int month, Long userId) {
        closingRepository.findByCompanyIdAndPeriodYearAndPeriodMonthAndKindAndStatus(companyId, year, month, "RESULT_TRANSFER", "POSTED")
                .ifPresent(c -> { throw new BusinessRuleViolationException(year + "-" + month + " dönemi için sonuç aktarım fişi zaten var."); });
        YearMonth ym = YearMonth.of(year, month);
        LocalDate entryDate = ym.atEndOfMonth();
        accountingPeriodLockService.assertNotLocked(companyId, entryDate);

        java.util.Set<String> plCodes = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .filter(a -> "GELIR".equals(a.getAccountType()) || "GIDER".equals(a.getAccountType()))
                .map(ChartOfAccount::getAccountCode).collect(java.util.stream.Collectors.toSet());

        Map<String, BigDecimal> net = new LinkedHashMap<>();
        for (Object[] row : journalEntryLineRepository.periodTotalsByPrefix(companyId, "6", ym.atDay(1), entryDate)) {
            addIf(net, plCodes, (String) row[0], (BigDecimal) row[1], (BigDecimal) row[2]);
        }
        for (Object[] row : journalEntryLineRepository.periodTotalsByPrefix(companyId, "7", ym.atDay(1), entryDate)) {
            addIf(net, plCodes, (String) row[0], (BigDecimal) row[1], (BigDecimal) row[2]);
        }
        net.values().removeIf(v -> v.signum() == 0);
        if (net.isEmpty()) {
            throw new BusinessRuleViolationException("Bu dönemde sonuç hesabına aktarılacak gelir/gider bakiyesi yok.");
        }

        BigDecimal resultBeforeTax = BigDecimal.ZERO; // + kâr, - zarar
        List<JournalEntryLine> lines = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : net.entrySet()) {
            BigDecimal bal = e.getValue(); // borç - alacak (debit balance positive)
            if (bal.signum() > 0) {         // gider (debit bakiye) → alacaklandır, 690 borç
                lines.add(line(e.getKey(), bal, false, "Sonuç aktarımı"));
                resultBeforeTax = resultBeforeTax.subtract(bal);
            } else {                        // gelir (credit bakiye) → borçlandır, 690 alacak
                lines.add(line(e.getKey(), bal.negate(), true, "Sonuç aktarımı"));
                resultBeforeTax = resultBeforeTax.add(bal.negate());
            }
        }
        // bkz. test.md 2. tur BUG-R2-001 - eskiden sonuç YALNIZCA 690.01'e yazılıyor, 690 hiçbir
        // motor tarafından özkaynağa kapatılmadığından bilançoda "orphan" bir 690 bakiyesi
        // kalıyordu (ve FiscalYearClosingService 690'ı hiç görmeden P&L'i doğrudan 590/591'e
        // kapattığından iki motor tutarsızdı). Artık 690 bu fişin İÇİNDE 590.01/591.01'e
        // (Dönem Net Kârı/Zararı - Özkaynak) devredilir: 690 turnover TDHP görünürlüğü için
        // korunur ama net bakiyesi SIFIRA iner; sonuç 590/591'de birikir (FiscalYearClosingService
        // ile AYNI hedef). 691/692 ara hesapları bilinçli olarak atlanır (bkz. PROGRESS madde 54/56).
        // Fiş tipi MAHSUP kalır (KAPANIS DEĞİL): ProfitLossCalculationService MAHSUP'u görür,
        // böylece yıl sonu FiscalYearClosingService bu ayları "net sıfır" görür ve YALNIZCA
        // devredilmemiş ayları 590/591'e kapatır - çift sayım OLMAZ. (Sonuç Aktarımı yapılmış bir
        // ayın Gelir Tablosu o ay için sıfır görünür - dönem kapandığı için beklenen davranış.)
        fiscalYearClosingService.ensureProfitLossEquityAccounts(companyId);
        String resultAccount = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.PERIOD_RESULT_690);
        if (resultBeforeTax.signum() >= 0) {
            lines.add(line(resultAccount, resultBeforeTax, false, "Dönem Kârı - sonuç hesabı"));
            lines.add(line(resultAccount, resultBeforeTax, true, "690 → 590 devir"));
            lines.add(line(accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.NET_PROFIT_590), resultBeforeTax, false, "Dönem Net Kârı (Özkaynak)"));
        } else {
            lines.add(line(resultAccount, resultBeforeTax.negate(), true, "Dönem Zararı - sonuç hesabı"));
            lines.add(line(resultAccount, resultBeforeTax.negate(), false, "690 → 591 devir"));
            lines.add(line(accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.NET_LOSS_591), resultBeforeTax.negate(), true, "Dönem Net Zararı (Özkaynak)"));
        }

        JournalEntry entry = buildEntry(companyId, entryDate, userId,
                "Dönem Sonu Sonuç Aktarımı (" + year + "/" + String.format("%02d", month) + ") - 690 → 590/591", lines);
        JournalEntry saved = journalEntryRepository.save(entry);
        return recordClosing(companyId, year, month, "RESULT_TRANSFER", saved.getId(), resultBeforeTax.abs(), userId);
    }

    @Transactional
    public PeriodEndClosing reverse(Long companyId, Long closingId, Long userId) {
        PeriodEndClosing c = closingRepository.findById(closingId)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Kapanış koşusu bulunamadı: id=" + closingId));
        if (!"POSTED".equals(c.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca AKTİF bir kapanış koşusu geri alınabilir.");
        }
        JournalEntry original = journalEntryRepository.findById(c.getJournalEntryId())
                .orElseThrow(() -> new IllegalStateException("Orijinal fiş bulunamadı"));
        accountingPeriodLockService.assertNotLocked(companyId, original.getEntryDate());

        List<JournalEntryLine> rev = new ArrayList<>();
        for (JournalEntryLine l : original.getLines()) {
            BigDecimal amt = nz(l.getDebit()).signum() > 0 ? l.getDebit() : l.getCredit();
            boolean debit = nz(l.getCredit()).signum() > 0; // ters
            rev.add(line(l.getAccountCode(), amt, debit, "İptal - " + (l.getDescription() == null ? "" : l.getDescription())));
        }
        JournalEntry reversal = buildEntry(companyId, original.getEntryDate(), userId,
                "İptal - " + original.getDescription(), rev);
        JournalEntry saved = journalEntryRepository.save(reversal);

        c.setStatus("REVERSED");
        c.setReversalEntryId(saved.getId());
        return closingRepository.save(c);
    }

    // ── helpers ──
    private void addIf(Map<String, BigDecimal> net, java.util.Set<String> plCodes, String acc, BigDecimal d, BigDecimal cr) {
        if (!plCodes.contains(acc)) {
            return;
        }
        net.merge(acc, d.subtract(cr), BigDecimal::add);
    }

    private PeriodEndClosing recordClosing(Long companyId, int year, int month, String kind, Long entryId, BigDecimal total, Long userId) {
        PeriodEndClosing c = new PeriodEndClosing();
        c.setCompanyId(companyId);
        c.setPeriodYear(year);
        c.setPeriodMonth(month);
        c.setKind(kind);
        c.setStatus("POSTED");
        c.setJournalEntryId(entryId);
        c.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP));
        c.setCreatedAt(LocalDateTime.now());
        c.setCreatedBy(userId);
        return closingRepository.save(c);
    }

    private JournalEntry buildEntry(Long companyId, LocalDate date, Long userId, String description, List<JournalEntryLine> lines) {
        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(resilientJournalNumberService.next(companyId)); // bkz. test.md KAT-MUHASEBE-16
        entry.setEntryDate(date);
        entry.setEntryType(JournalEntryType.MAHSUP);
        entry.setVoucherType(com.serp.domain.accounting.JournalVoucherType.MAHSUP);
        entry.setDescription(description);
        entry.setCreatedBy(userId);
        entry.setCreatedAt(LocalDateTime.now());
        entry.setStatus(JournalStatus.POSTED);
        lines.forEach(entry::addLine);
        return entry;
    }

    private static JournalEntryLine line(String accountCode, BigDecimal amount, boolean debit, String desc) {
        JournalEntryLine l = new JournalEntryLine();
        l.setAccountCode(accountCode);
        l.setDescription(desc);
        BigDecimal a = amount.abs().setScale(2, RoundingMode.HALF_UP);
        if (debit) {
            l.setDebit(a);
        } else {
            l.setCredit(a);
        }
        return l;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
