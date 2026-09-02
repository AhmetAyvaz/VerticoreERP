package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterLockStatus;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.BusinessRuleViolationException;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 127 FAZ 5 - spec §8 "HARD LOCK" Layer 3 (Service) + §9. e-Defter kilidi
 * LOCKED olan bir dönemin tarih aralığına yeni yevmiye kaydı POSTALANAMAZ ve mevcut kayıtlar
 * DEĞİŞTİRİLEMEZ. {@link com.serp.service.AccountingPeriodLockService} bu kontrolü kendi
 * "kapanmış dönem" kontrolüne EK olarak çağırır - böylece fatura onayı / tahsilat-ödeme /
 * manuel fiş postalama akışlarının HEPSİ e-Defter kilidine de tabidir.
 *
 * <p>Muhasebe kapanışı (FiscalYear/ACCT_LOCK_DATE) ile e-Defter kilidi AYRI kavramlardır
 * (spec §6): bir dönem muhasebe açık ama e-Defter kilitli olabilir (numaralandırıldı, henüz
 * GİB'e gönderilmedi).
 */
@Service
public class EdefterJournalLockService {

    private final EdefterPeriodRepository periodRepository;

    public EdefterJournalLockService(EdefterPeriodRepository periodRepository) {
        this.periodRepository = periodRepository;
    }

    /** @throws BusinessRuleViolationException verilen tarih e-Defter kilitli bir döneme düşüyorsa. */
    public void assertNotEdefterLocked(Long companyId, LocalDate entryDate) {
        if (companyId == null || entryDate == null) {
            return;
        }
        boolean locked = !periodRepository
                .findByCompanyIdAndStartDateLessThanEqualAndEndDateGreaterThanEqualAndEdefterLockStatus(
                        companyId, entryDate, entryDate, EdefterLockStatus.LOCKED)
                .isEmpty();
        if (locked) {
            throw new BusinessRuleViolationException(
                    "İşlem tarihi (" + entryDate + ") e-Defter açısından KİLİTLİ bir döneme ait - "
                            + "bu döneme yeni yevmiye kaydı postalanamaz / mevcut kayıt değiştirilemez "
                            + "(e-Defter numaralandırması yapıldı). Gerekli düzeltmeler için Düzeltme Vakası (Correction Case) kullanın.");
        }
    }

    public boolean isEdefterLocked(Long companyId, LocalDate entryDate) {
        if (companyId == null || entryDate == null) {
            return false;
        }
        return !periodRepository
                .findByCompanyIdAndStartDateLessThanEqualAndEndDateGreaterThanEqualAndEdefterLockStatus(
                        companyId, entryDate, entryDate, EdefterLockStatus.LOCKED)
                .isEmpty();
    }
}
