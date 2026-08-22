package com.serp.service;

import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.repository.FiscalYearRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PHASE 1 (Muhasebe Altyapısı) — bkz. PHASE 0 raporu §7 (Mali Yıl) ve CONFLICT #2 (onaylandı).
 * Mali Yıl'ın kendisi hiçbir muhasebe hesaplaması YAPMAZ (kapanış/açılış fişi üretimi gibi
 * gerçek muhasebe etkileri PHASE 3 — Journal Engine — kapsamındadır); burası yalnızca
 * OPEN/CLOSED/LOCKED durum makinesini ve tarih-aralığı çakışma kontrolünü barındırır.
 */
@Service
public class FiscalYearService {

    private final FiscalYearRepository fiscalYearRepository;

    public FiscalYearService(FiscalYearRepository fiscalYearRepository) {
        this.fiscalYearRepository = fiscalYearRepository;
    }

    public List<FiscalYear> list(Long companyId) {
        return fiscalYearRepository.findByCompanyIdOrderByStartDateDesc(companyId);
    }

    @Transactional
    public FiscalYear create(Long companyId, LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new BusinessRuleViolationException("Başlangıç ve Bitiş Tarihi zorunludur.");
        }
        if (!endDate.isAfter(startDate)) {
            throw new BusinessRuleViolationException("Bitiş Tarihi, Başlangıç Tarihinden sonra olmalıdır.");
        }
        boolean overlaps = fiscalYearRepository.findByCompanyIdOrderByStartDateDesc(companyId).stream()
                .anyMatch(fy -> !endDate.isBefore(fy.getStartDate()) && !startDate.isAfter(fy.getEndDate()));
        if (overlaps) {
            throw new BusinessRuleViolationException(
                    "Seçilen tarih aralığı mevcut bir Mali Yıl ile çakışıyor.");
        }
        FiscalYear fiscalYear = new FiscalYear();
        fiscalYear.setCompanyId(companyId);
        fiscalYear.setStartDate(startDate);
        fiscalYear.setEndDate(endDate);
        fiscalYear.setStatus(FiscalYearStatus.OPEN);
        fiscalYear.setCreatedAt(LocalDateTime.now());
        return fiscalYearRepository.save(fiscalYear);
    }

    @Transactional
    public FiscalYear close(Long id, Long companyId) {
        FiscalYear fiscalYear = getOwned(id, companyId);
        if (fiscalYear.getStatus() != FiscalYearStatus.OPEN) {
            throw new BusinessRuleViolationException("Yalnızca OPEN durumundaki bir Mali Yıl kapatılabilir.");
        }
        fiscalYear.setStatus(FiscalYearStatus.CLOSED);
        return fiscalYearRepository.save(fiscalYear);
    }

    @Transactional
    public FiscalYear lock(Long id, Long companyId) {
        FiscalYear fiscalYear = getOwned(id, companyId);
        if (fiscalYear.getStatus() != FiscalYearStatus.CLOSED) {
            throw new BusinessRuleViolationException("Yalnızca CLOSED durumundaki bir Mali Yıl kilitlenebilir.");
        }
        fiscalYear.setStatus(FiscalYearStatus.LOCKED);
        return fiscalYearRepository.save(fiscalYear);
    }

    /** bkz. GÖREV bölüm 7 - "Yetkili kullanıcı için... reopen mekanizması korunmalıdır."
     * CLOSED veya LOCKED'dan (ikisinden de) OPEN'a döner - LOCKED'dan reopen özellikle
     * istisnai/denetimli bir işlemdir, bu yüzden çağıran yerde (Controller) ayrıca
     * `PermissionService.requireAdminOrManager` ile korunur. */
    @Transactional
    public FiscalYear reopen(Long id, Long companyId) {
        FiscalYear fiscalYear = getOwned(id, companyId);
        if (fiscalYear.getStatus() == FiscalYearStatus.OPEN) {
            throw new BusinessRuleViolationException("Mali Yıl zaten OPEN durumunda.");
        }
        fiscalYear.setStatus(FiscalYearStatus.OPEN);
        return fiscalYearRepository.save(fiscalYear);
    }

    private FiscalYear getOwned(Long id, Long companyId) {
        return fiscalYearRepository
                .findById(id)
                .filter(fy -> companyId.equals(fy.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Mali Yıl bulunamadı: id=" + id));
    }
}
