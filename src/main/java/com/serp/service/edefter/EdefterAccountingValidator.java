package com.serp.service.edefter;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.edefter.EdefterEnums.PrecheckGroup;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 4 - spec §11. Muhasebe validasyonları (AUD-001 .. AUD-010).
 * SALT-OKUNUR: yalnızca bulgu üretir, hiçbir kaydı değiştirmez.
 */
@Component
public class EdefterAccountingValidator {

    private final JournalEntryRepository journalEntryRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final FiscalYearRepository fiscalYearRepository;

    public EdefterAccountingValidator(
            JournalEntryRepository journalEntryRepository,
            ChartOfAccountRepository chartOfAccountRepository,
            FiscalYearRepository fiscalYearRepository) {
        this.journalEntryRepository = journalEntryRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.fiscalYearRepository = fiscalYearRepository;
    }

    public List<EdefterPrecheckFinding> validate(EdefterPeriod period) {
        Long companyId = period.getCompanyId();
        List<JournalEntry> all = journalEntryRepository.findByCompanyIdAndEntryDateBetweenOrderByEntryDateAscIdAsc(
                companyId, period.getStartDate(), period.getEndDate());
        Set<String> validCodes = chartOfAccountRepository.findByCompanyId(companyId).stream()
                .filter(a -> !Boolean.TRUE.equals(a.getIsDeleted()))
                .map(ChartOfAccount::getAccountCode)
                .collect(Collectors.toSet());
        FiscalYear fy = fiscalYearRepository.findById(period.getFiscalYearId()).orElse(null);

        List<EdefterPrecheckFinding> f = new java.util.ArrayList<>();
        var G = PrecheckGroup.ACCOUNTING;

        boolean anyNonDeletedPosted = false;
        for (JournalEntry e : all) {
            if (Boolean.TRUE.equals(e.getIsDeleted())) {
                continue;
            }
            // AUD-001 - taslak fiş
            if (e.getStatus() == JournalStatus.DRAFT) {
                f.add(EdefterPrecheckFinding.error(G, "AUD-001", "JournalEntry", e.getId(),
                        "Taslak (DRAFT) yevmiye fişi e-Defter'e dahil edilemez: " + e.getEntryNumber()));
                continue;
            }
            if (e.getStatus() != JournalStatus.POSTED) {
                continue; // CANCELLED - kapsam dışı
            }
            anyNonDeletedPosted = true;

            // AUD-006 - şirket tutarlılığı
            if (!companyId.equals(e.getCompanyId())) {
                f.add(EdefterPrecheckFinding.error(G, "AUD-006", "JournalEntry", e.getId(),
                        "Fiş farklı bir şirkete ait: " + e.getEntryNumber()));
            }
            // AUD-005 - dönem aralığı
            if (e.getEntryDate().isBefore(period.getStartDate()) || e.getEntryDate().isAfter(period.getEndDate())) {
                f.add(EdefterPrecheckFinding.error(G, "AUD-005", "JournalEntry", e.getId(),
                        "Fiş tarihi (" + e.getEntryDate() + ") dönem aralığının dışında."));
            }
            // AUD-009 - mali yıl aralığı
            if (fy != null && (e.getEntryDate().isBefore(fy.getStartDate()) || e.getEntryDate().isAfter(fy.getEndDate()))) {
                f.add(EdefterPrecheckFinding.error(G, "AUD-009", "JournalEntry", e.getId(),
                        "Fiş tarihi mali yıl aralığının (" + fy.getStartDate() + ".." + fy.getEndDate() + ") dışında."));
            }
            // AUD-010 - bayat numaralandırma (dönem NUMBERED değilken numara atanmış)
            if (e.getEdefterJournalNumber() != null && !period.getStatus().isJournalHardLocked()) {
                f.add(EdefterPrecheckFinding.warning(G, "AUD-010", "JournalEntry", e.getId(),
                        "Fişte bayat e-Defter numarası var (" + e.getEdefterJournalNumber()
                                + ") ama dönem henüz numaralandırılmadı - önceki yarım kalan çalıştırmadan kalmış olabilir."));
            }

            BigDecimal debit = BigDecimal.ZERO;
            BigDecimal credit = BigDecimal.ZERO;
            for (JournalEntryLine l : e.getLines()) {
                BigDecimal d = nz(l.getDebit());
                BigDecimal c = nz(l.getCredit());
                debit = debit.add(d);
                credit = credit.add(c);

                // AUD-003 - geçersiz tutar
                if (d.signum() < 0 || c.signum() < 0) {
                    f.add(EdefterPrecheckFinding.error(G, "AUD-003", "JournalEntryLine", l.getId(),
                            "Negatif tutar (fiş " + e.getEntryNumber() + ", hesap " + l.getAccountCode() + ")."));
                }
                if (d.signum() != 0 && c.signum() != 0) {
                    f.add(EdefterPrecheckFinding.error(G, "AUD-003", "JournalEntryLine", l.getId(),
                            "Satırda hem Borç hem Alacak dolu (fiş " + e.getEntryNumber() + ")."));
                }
                if (d.signum() == 0 && c.signum() == 0) {
                    f.add(EdefterPrecheckFinding.error(G, "AUD-003", "JournalEntryLine", l.getId(),
                            "Satırda Borç ve Alacak birlikte sıfır (fiş " + e.getEntryNumber() + ")."));
                }
                // AUD-004 - geçersiz hesap kodu
                if (l.getAccountCode() == null || !validCodes.contains(l.getAccountCode())) {
                    f.add(EdefterPrecheckFinding.error(G, "AUD-004", "JournalEntryLine", l.getId(),
                            "Tek Düzen Hesap Planı'nda olmayan/silinmiş hesap kodu: " + l.getAccountCode()
                                    + " (fiş " + e.getEntryNumber() + ")."));
                }
                // AUD-007 / AUD-008 - döviz
                if (l.getOriginalCurrency() != null && !l.getOriginalCurrency().isBlank()) {
                    if (l.getOriginalCurrency().length() != 3) {
                        f.add(EdefterPrecheckFinding.warning(G, "AUD-007", "JournalEntryLine", l.getId(),
                                "Geçersiz para birimi kodu: '" + l.getOriginalCurrency() + "' (ISO 4217, 3 harf bekleniyor)."));
                    }
                    if (!"TRY".equalsIgnoreCase(l.getOriginalCurrency())
                            && (l.getExchangeRate() == null || l.getExchangeRate().signum() <= 0)) {
                        f.add(EdefterPrecheckFinding.error(G, "AUD-008", "JournalEntryLine", l.getId(),
                                "Yabancı para (" + l.getOriginalCurrency() + ") satırında geçerli bir kur bilgisi yok (fiş "
                                        + e.getEntryNumber() + ")."));
                    }
                }
            }
            // AUD-002 - denge
            if (debit.compareTo(credit) != 0) {
                f.add(EdefterPrecheckFinding.error(G, "AUD-002", "JournalEntry", e.getId(),
                        "Fiş dengesiz: Borç " + debit + " ≠ Alacak " + credit + " (" + e.getEntryNumber() + ")."));
            }
        }

        // AUD (bilgi) - dönemde hiç kayıt yoksa
        if (!anyNonDeletedPosted) {
            f.add(EdefterPrecheckFinding.info(G, "AUD-000", "EdefterPeriod", period.getId(),
                    "Dönemde e-Defter kapsamında (POSTED, silinmemiş) yevmiye fişi bulunmuyor - boş defter üretilecek."));
        }
        return f;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
