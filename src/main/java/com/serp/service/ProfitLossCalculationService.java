package com.serp.service;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * PHASE 6 (Muhasebe Altyapısı) — {@code AccountingReportController}in `balanceSheet()`
 * (590/591 dinamik enjeksiyonu) ve `incomeStatement()` (waterfall) tarafından ORTAK
 * kullanılan GELİR/GİDER hesap-bazlı net bakiye hesaplayıcısı. Bu, iki raporun Dönem Net
 * Kârı/Zararı rakamının HER ZAMAN tutarlı olmasını YAPISAL olarak garanti eder (bkz.
 * PROGRESS.md madde 54). Başlangıçta `AccountingReportController` içinde private bir
 * metoddu; **Fiscal Year kapanışına gerçek ACILIS/KAPANIS fişi üretimi** eklenirken
 * `FiscalYearClosingService`nin de AYNI hesaplamaya ihtiyaç duyması üzerine bağımsız bir
 * servise taşındı (kontrolcü içinde iki farklı servisin paylaşacağı iş mantığı barındırmak
 * yanlış katmanlama olurdu).
 *
 * <p>{@code entryType == KAPANIS} olan fişler bu hesaplamaya BİLİNÇLİ olarak DAHİL EDİLMEZ:
 * bir KAPANIŞ fişi, tanımı gereği GELİR/GİDER hesaplarını SIFIRLAYAN satırlar içerir (bkz.
 * {@link com.serp.service.FiscalYearClosingService}) - bunlar hesaba katılsaydı, kapanışın
 * gerçekleştiği tarihi kapsayan bir dönem için Gelir Tablosu sorgulandığında (ki bu dönem
 * TİPİK OLARAK tam da kapanan mali yılın kendisidir) faaliyet sonucu YANLIŞLIKLA sıfır
 * görünürdü. Bu hariç tutma sayesinde Gelir Tablosu HER ZAMAN gerçek OPERASYONEL faaliyeti
 * yansıtır; kapanış fişinin GERÇEK 590/591 bakiyesi ise (bunlar GELİR/GİDER değil OZKAYNAK
 * tipinde olduğundan) zaten bu filtrenin DIŞINDA kalır ve Bilanço'nun normal roll-up'ında
 * doğal olarak görünür.
 */
@Service
public class ProfitLossCalculationService {

    private final JournalEntryRepository journalEntryRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;

    public ProfitLossCalculationService(
            JournalEntryRepository journalEntryRepository, ChartOfAccountRepository chartOfAccountRepository) {
        this.journalEntryRepository = journalEntryRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    /** bkz. sınıf yorumu - GELİR/GİDER tipi hesapların {@code [periodStart, periodEnd]}
     * aralığındaki POSTED (ve KAPANIS OLMAYAN) hareketlerini HESAP BAZINDA (accountCode ->
     * net) Alacak-Borç formülüyle toplar. */
    public Map<String, BigDecimal> computeAccountNetSums(Long companyId, LocalDate periodStart, LocalDate periodEnd) {
        Set<String> profitLossAccountCodes = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .filter(a -> "GELIR".equals(a.getAccountType()) || "GIDER".equals(a.getAccountType()))
                .map(ChartOfAccount::getAccountCode)
                .collect(Collectors.toSet());

        Map<String, BigDecimal> net = new HashMap<>();
        for (JournalEntry entry : journalEntryRepository.findAll()) {
            if (!companyId.equals(entry.getCompanyId()) || Boolean.TRUE.equals(entry.getIsDeleted())) {
                continue;
            }
            if (entry.getStatus() != JournalStatus.POSTED || entry.getEntryType() == JournalEntryType.KAPANIS) {
                continue;
            }
            LocalDate d = entry.getEntryDate();
            if (d.isBefore(periodStart) || d.isAfter(periodEnd)) {
                continue;
            }
            for (JournalEntryLine line : entry.getLines()) {
                if (!profitLossAccountCodes.contains(line.getAccountCode())) {
                    continue;
                }
                net.merge(line.getAccountCode(), nz(line.getCredit()).subtract(nz(line.getDebit())), BigDecimal::add);
            }
        }
        return net;
    }

    /** bkz. computeAccountNetSums() - hesap bazlı sonuçların TOPLAMI (Dönem Net Kârı/Zararı). */
    public BigDecimal computeNetResult(Long companyId, LocalDate periodStart, LocalDate periodEnd) {
        return computeAccountNetSums(companyId, periodStart, periodEnd).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
