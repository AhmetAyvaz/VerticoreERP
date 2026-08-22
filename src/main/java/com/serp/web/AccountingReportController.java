package com.serp.web;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.report.LedgerLineDto;
import com.serp.web.dto.report.TrialBalanceRowDto;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Basitlestirme notu: Bilanco/Gelir Tablosu burada, chart_of_accounts.
 * account_type alanina (AKTIF/PASIF/GELIR/GIDER) gore Mizan bakiyelerinin
 * toplanmasiyla hesaplanir - donem kapatma/acilis fisi gibi ileri
 * muhasebe kavramlari Faz 1 kapsami disidir.
 */
@RestController
@RequestMapping("/api/accounting/reports")
public class AccountingReportController {

    private final JournalEntryRepository journalEntryRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;

    public AccountingReportController(
            JournalEntryRepository journalEntryRepository, ChartOfAccountRepository chartOfAccountRepository) {
        this.journalEntryRepository = journalEntryRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    @GetMapping("/trial-balance")
    @Transactional(readOnly = true)
    public List<TrialBalanceRowDto> trialBalance() {
        return computeTrialBalance().values().stream()
                .sorted(Comparator.comparing(TrialBalanceRowDto::getAccountCode))
                .toList();
    }

    @GetMapping("/balance-sheet")
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> balanceSheet() {
        return computeTrialBalance().values().stream()
                .filter(row -> "AKTIF".equals(row.getAccountType()) || "PASIF".equals(row.getAccountType()))
                .collect(java.util.stream.Collectors.groupingBy(
                        TrialBalanceRowDto::getAccountType,
                        LinkedHashMap::new,
                        java.util.stream.Collectors.reducing(BigDecimal.ZERO, TrialBalanceRowDto::getBalance, BigDecimal::add)));
    }

    @GetMapping("/income-statement")
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> incomeStatement() {
        return computeTrialBalance().values().stream()
                .filter(row -> "GELIR".equals(row.getAccountType()) || "GIDER".equals(row.getAccountType()))
                .collect(java.util.stream.Collectors.groupingBy(
                        TrialBalanceRowDto::getAccountType,
                        LinkedHashMap::new,
                        java.util.stream.Collectors.reducing(BigDecimal.ZERO, TrialBalanceRowDto::getBalance, BigDecimal::add)));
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

    private Map<String, TrialBalanceRowDto> computeTrialBalance() {
        Long companyId = CurrentUser.get().companyId();
        Map<String, ChartOfAccount> accountsByCode = chartOfAccountRepository.findAll().stream()
                .filter(a -> companyId.equals(a.getCompanyId()))
                .collect(java.util.stream.Collectors.toMap(ChartOfAccount::getAccountCode, a -> a, (a, b) -> a));

        Map<String, TrialBalanceRowDto> result = new LinkedHashMap<>();
        for (JournalEntry entry : journalEntryRepository.findAll()) {
            if (!companyId.equals(entry.getCompanyId()) || Boolean.TRUE.equals(entry.getIsDeleted())) {
                continue;
            }
            // bkz. PHASE 1 (Muhasebe Altyapısı) - GÖREV §9: raporlar YALNIZCA POSTED fişleri
            // içerir; DRAFT/CANCELLED hariç tutulur (bu ilkel/toplam-bazlı hesaplama PHASE 4-6'da
            // tarih/mali-yıl filtreli, waterfall yapıya sahip gerçek Mizan/Bilanço/Gelir
            // Tablosu ile YENİDEN YAZILACAK - bkz. AGENT_PROGRESS.md - ama status filtresi
            // muhasebe doğruluğu önceliği gereği burada, o yeniden yazım BEKLENMEDEN uygulanır).
            if (entry.getStatus() != JournalStatus.POSTED) {
                continue;
            }
            for (JournalEntryLine line : entry.getLines()) {
                TrialBalanceRowDto row = result.computeIfAbsent(line.getAccountCode(), code -> {
                    ChartOfAccount account = accountsByCode.get(code);
                    return new TrialBalanceRowDto(
                            code,
                            account == null ? code : account.getAccountName(),
                            account == null ? null : account.getAccountType(),
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO);
                });
                row.setTotalDebit(row.getTotalDebit().add(line.getDebit() == null ? BigDecimal.ZERO : line.getDebit()));
                row.setTotalCredit(row.getTotalCredit().add(line.getCredit() == null ? BigDecimal.ZERO : line.getCredit()));
                row.setBalance(row.getTotalDebit().subtract(row.getTotalCredit()));
            }
        }
        return result;
    }
}
