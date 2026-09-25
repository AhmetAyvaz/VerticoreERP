package com.serp.service;

import com.serp.domain.company.FiscalYearStatus;
import com.serp.repository.FiscalYearRepository;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/**
 * bkz. ERP Sistem Bütünlüğü Denetimi bulgusu 1.2 - "Kapanmış Dönem Koruması Yalnızca Manuel
 * Yevmiye Fişini Kapsıyordu": Mali Yıl (OPEN/CLOSED/LOCKED) + `ACCT_LOCK_DATE` kontrolü eskiden
 * yalnızca {@code JournalEntryController#assertNotLocked}'ta (manuel fiş post/update/delete)
 * uygulanıyordu; {@link JournalPostingService} (fatura onayı/GİB) ve
 * {@link FinanceJournalPostingService} (Tahsilat/Ödeme) - yani gerçek Yevmiye Fişi hacminin
 * BÜYÜK ÇOĞUNLUĞU - bu korumayı tamamen atlıyordu. Ortak mantık buraya taşındı, üç çağıran
 * (JournalEntryController, JournalPostingService, FinanceJournalPostingService) da AYNI kuralı
 * uygular - artık kapanmış bir döneme fatura onaylanarak/tahsilat-ödeme girilerek de otomatik
 * Yevmiye Fişi postalanamaz.
 */
@Service
public class AccountingPeriodLockService {

    private final FiscalYearRepository fiscalYearRepository;
    private final SystemParameterService systemParameterService;
    private final com.serp.service.edefter.EdefterJournalLockService edefterJournalLockService;

    public AccountingPeriodLockService(
            FiscalYearRepository fiscalYearRepository,
            SystemParameterService systemParameterService,
            com.serp.service.edefter.EdefterJournalLockService edefterJournalLockService) {
        this.fiscalYearRepository = fiscalYearRepository;
        this.systemParameterService = systemParameterService;
        this.edefterJournalLockService = edefterJournalLockService;
    }

    /**
     * @throws BusinessRuleViolationException Mali Yıl OPEN değilse (CLOSED/LOCKED) veya
     *     {@code entryDate}, {@code ACCT_LOCK_DATE}'den önce/eşitse. Şirkette o tarihi kapsayan
     *     bir Mali Yıl hiç TANIMLI değilse (henüz kurulmamışsa) Mali Yıl kısıtı UYGULANMAZ (bkz.
     *     FiscalYearRepository javadoc - geriye dönük uyumluluk).
     */
    public void assertNotLocked(Long companyId, LocalDate entryDate) {
        fiscalYearRepository
                .findByCompanyIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(companyId, entryDate, entryDate)
                .ifPresent(fiscalYear -> {
                    if (fiscalYear.getStatus() != FiscalYearStatus.OPEN) {
                        throw new BusinessRuleViolationException(
                                "İşlem tarihinin (" + entryDate + ") ait olduğu Mali Yıl " + fiscalYear.getStatus()
                                        + " durumunda - kayıt/postalama yapılamaz.");
                    }
                });
        String lockDateStr = systemParameterService.getString(companyId, "ACCT_LOCK_DATE", null);
        if (lockDateStr != null && !lockDateStr.isBlank()) {
            LocalDate lockDate = LocalDate.parse(lockDateStr);
            if (!entryDate.isAfter(lockDate)) {
                throw new BusinessRuleViolationException(
                        "İşlem tarihi (" + entryDate + ") muhasebe kilit tarihinin (" + lockDate + ") üzerinde/öncesinde - işlem yapılamaz.");
            }
        }
        // bkz. PROGRESS madde 127 FAZ 5 - e-Defter kilidi (muhasebe kapanışından AYRI, spec §6/§8).
        edefterJournalLockService.assertNotEdefterLocked(companyId, entryDate);
    }

    /**
     * bkz. test.md BUG-0003 - MANUEL Yevmiye Fişi tarihi (JournalEntryController create/post/
     * update), tanımlı hiçbir Mali Yıla düşmüyorsa (ör. yalnızca 2026 tanımlıyken 2025/2030/3000
     * tarihli fiş) REDDEDİLİR. Şirkette HİÇ Mali Yıl tanımlı değilse kısıt UYGULANMAZ (geriye
     * dönük uyumluluk). Otomatik postalamalar (fatura/tahsilat/amortisman/dönem-sonu) tarihlerini
     * gerçek belge/olaylardan aldığından bu ek kontrol ONLARA uygulanmaz - onlar için mevcut
     * {@link #assertNotLocked} (kapalı dönem) koruması yeterlidir.
     */
    public void assertDateWithinDefinedFiscalYear(Long companyId, LocalDate entryDate) {
        if (!fiscalYearRepository.existsByCompanyId(companyId)) {
            return;
        }
        boolean covered = fiscalYearRepository
                .findByCompanyIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(companyId, entryDate, entryDate)
                .isPresent();
        if (!covered) {
            throw new BusinessRuleViolationException(
                    "İşlem tarihi (" + entryDate + ") tanımlı hiçbir Mali Yıla düşmüyor. Önce ilgili Mali Yılı "
                            + "tanımlayın (Muhasebe → Mali Yıllar) ya da tarihi düzeltin.");
        }
    }

    /**
     * Denetim bulgusu: belge/tahsilat otomatik fişleri geçmiş (tanımlı mali yıl dışı) ve gelecek tarihle
     * postalanabiliyordu (2019/2027 tarihli fatura onaylandı, yevmiye numarası 2026 serisinden alındı).
     * Gelecek tarihli belge VUK 231 gereği düzenlenemez; tarih tanımlı bir Mali Yıla düşmelidir.
     */
    public void assertDocumentDate(Long companyId, LocalDate documentDate) {
        if (documentDate.isAfter(LocalDate.now())) {
            throw new BusinessRuleViolationException(
                    "Belge tarihi (" + documentDate + ") bugünden ileri olamaz.");
        }
        assertDateWithinDefinedFiscalYear(companyId, documentDate);
    }
}
