package com.serp.service;

import com.serp.domain.accounting.DepreciationScheduleEntry;
import com.serp.domain.accounting.FixedAsset;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.engine.PostingContext;
import com.serp.repository.DepreciationScheduleRepository;
import com.serp.repository.FixedAssetRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-008 / TC-EKRAN-008]) - Duran Varlık + Amortisman
 * motoru. Eşit Tutarlı (STRAIGHT_LINE) veya Azalan Bakiyeler (DECLINING_BALANCE); {@code
 * proRataFirstYear} ise kıst amortisman (ilk yıl aktife giriş ayından itibaren). Aylık plan
 * ({@code depreciation_schedule}) üretilir; "Amortisman Fişi Üret" ile bir dönemin tüm varlık
 * satırları TEK dengeli yevmiye fişine (770.20 / 257.01) toplanır (DEPRECIATION_POSTED).
 */
@Service
public class DepreciationService {

    private final FixedAssetRepository assetRepository;
    private final DepreciationScheduleRepository scheduleRepository;
    private final JournalPostingService journalPostingService;

    public DepreciationService(FixedAssetRepository assetRepository, DepreciationScheduleRepository scheduleRepository,
            JournalPostingService journalPostingService) {
        this.assetRepository = assetRepository;
        this.scheduleRepository = scheduleRepository;
        this.journalPostingService = journalPostingService;
    }

    public List<FixedAsset> list(Long companyId) {
        return assetRepository.findByCompanyIdOrderByAssetCodeAsc(companyId);
    }

    public List<DepreciationScheduleEntry> schedule(Long assetId) {
        return scheduleRepository.findByAssetIdOrderByPeriodYearAscPeriodMonthAsc(assetId);
    }

    @Transactional
    public FixedAsset save(Long companyId, Long userId, FixedAsset asset) {
        asset.setCompanyId(companyId);
        if (asset.getId() == null) {
            if (assetRepository.existsByCompanyIdAndAssetCode(companyId, asset.getAssetCode())) {
                throw new BusinessRuleViolationException("Bu demirbaş kodu zaten kayıtlı: " + asset.getAssetCode());
            }
            asset.setCreatedBy(userId);
        }
        FixedAsset saved = assetRepository.save(asset);
        rebuildSchedule(saved);
        return saved;
    }

    /** Amortisman planını (baştan) üretir. Zaten AKTARILMIŞ satırlar korunur, yalnızca
     * kalan (posted=false) satırlar yeniden hesaplanır. */
    @Transactional
    public void rebuildSchedule(FixedAsset asset) {
        List<DepreciationScheduleEntry> existing = scheduleRepository.findByAssetIdOrderByPeriodYearAscPeriodMonthAsc(asset.getId());
        BigDecimal postedAccum = existing.stream().filter(e -> Boolean.TRUE.equals(e.getPosted()))
                .map(DepreciationScheduleEntry::getDepreciationAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        int lastPostedIndex = -1;
        for (int i = 0; i < existing.size(); i++) {
            if (Boolean.TRUE.equals(existing.get(i).getPosted())) {
                lastPostedIndex = i;
            }
        }
        // aktarılmamış satırları sil
        for (int i = existing.size() - 1; i > lastPostedIndex; i--) {
            scheduleRepository.delete(existing.get(i));
        }

        BigDecimal cost = asset.getAcquisitionCost();
        BigDecimal salvage = nz(asset.getSalvageValue());
        BigDecimal depreciableBase = cost.subtract(salvage).max(BigDecimal.ZERO);
        int lifeMonths = Math.max(1, asset.getUsefulLifeYears() * 12);

        LocalDate start = asset.getAcquisitionDate();
        BigDecimal accum = postedAccum;
        List<DepreciationScheduleEntry> plan = new ArrayList<>();

        if ("DECLINING_BALANCE".equalsIgnoreCase(asset.getMethod())) {
            BigDecimal rate = asset.getDecliningRate() != null && asset.getDecliningRate().signum() > 0
                    ? asset.getDecliningRate().divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP)
                    : BigDecimal.valueOf(2).divide(BigDecimal.valueOf(asset.getUsefulLifeYears()), 6, RoundingMode.HALF_UP);
            if (rate.compareTo(new BigDecimal("0.50")) > 0) {
                rate = new BigDecimal("0.50"); // VUK azalan bakiyeler tavanı %50
            }
            BigDecimal bookValue = cost.subtract(accum);
            for (int y = 0; y < asset.getUsefulLifeYears(); y++) {
                BigDecimal yearDepr = (y == asset.getUsefulLifeYears() - 1)
                        ? bookValue.subtract(salvage).max(BigDecimal.ZERO)  // son yıl: kalanı bitir
                        : bookValue.multiply(rate).setScale(2, RoundingMode.HALF_UP);
                BigDecimal monthly = yearDepr.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
                for (int m = 0; m < 12; m++) {
                    BigDecimal amt = (m == 11) ? yearDepr.subtract(monthly.multiply(BigDecimal.valueOf(11))) : monthly;
                    accum = accum.add(amt);
                    bookValue = bookValue.subtract(amt);
                    plan.add(entry(asset, start.plusMonths((long) y * 12 + m), amt, accum, cost.subtract(accum)));
                }
            }
        } else {
            BigDecimal monthly = depreciableBase.divide(BigDecimal.valueOf(lifeMonths), 2, RoundingMode.HALF_UP);
            BigDecimal remaining = depreciableBase.subtract(accum);
            int monthsDone = lastPostedIndex + 1;
            int monthsLeft = lifeMonths - monthsDone;
            for (int m = 0; m < monthsLeft; m++) {
                BigDecimal amt = (m == monthsLeft - 1) ? remaining.max(BigDecimal.ZERO) : monthly;
                if (amt.signum() <= 0) {
                    break;
                }
                accum = accum.add(amt);
                remaining = remaining.subtract(amt);
                plan.add(entry(asset, start.plusMonths((long) monthsDone + m), amt, accum, cost.subtract(accum)));
            }
        }
        scheduleRepository.saveAll(plan);
    }

    private DepreciationScheduleEntry entry(FixedAsset asset, LocalDate period, BigDecimal amt, BigDecimal accumAfter, BigDecimal bookAfter) {
        DepreciationScheduleEntry e = new DepreciationScheduleEntry();
        e.setCompanyId(asset.getCompanyId());
        e.setAssetId(asset.getId());
        e.setPeriodYear(period.getYear());
        e.setPeriodMonth(period.getMonthValue());
        e.setDepreciationAmount(amt.setScale(2, RoundingMode.HALF_UP));
        e.setAccumulatedAfter(accumAfter.setScale(2, RoundingMode.HALF_UP));
        e.setBookValueAfter(bookAfter.setScale(2, RoundingMode.HALF_UP));
        e.setPosted(false);
        return e;
    }

    /** Bir dönemin (yıl+ay) aktarılmamış tüm amortisman satırlarını TEK dengeli yevmiye
     * fişine toplar (770.20 borç / 257.01 alacak). */
    @Transactional
    public JournalEntry postPeriod(Long companyId, int year, int month, Long userId) {
        List<DepreciationScheduleEntry> due = scheduleRepository
                .findByCompanyIdAndPeriodYearAndPeriodMonthAndPostedFalse(companyId, year, month);
        if (due.isEmpty()) {
            throw new BusinessRuleViolationException(year + "-" + String.format("%02d", month)
                    + " döneminde aktarılacak amortisman satırı yok.");
        }
        BigDecimal total = due.stream().map(DepreciationScheduleEntry::getDepreciationAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);

        JournalEntry entry = journalPostingService.post(PostingContext.builder()
                .companyId(companyId)
                .eventType(PostingEventType.DEPRECIATION_POSTED)
                .sourceDocumentId((long) (year * 100 + month))
                .netTotal(total)
                .entryDate(LocalDate.of(year, month, 1).withDayOfMonth(LocalDate.of(year, month, 1).lengthOfMonth()))
                .createdBy(userId)
                .description("Dönem Sonu Amortisman Fişi - " + year + "/" + String.format("%02d", month))
                .build());

        for (DepreciationScheduleEntry e : due) {
            e.setPosted(true);
            e.setJournalEntryId(entry.getId());
            scheduleRepository.save(e);
            FixedAsset asset = assetRepository.findById(e.getAssetId()).orElse(null);
            if (asset != null) {
                asset.setAccumulatedDepreciation(nz(asset.getAccumulatedDepreciation()).add(e.getDepreciationAmount()));
                if (asset.getAccumulatedDepreciation().compareTo(asset.getAcquisitionCost().subtract(nz(asset.getSalvageValue()))) >= 0) {
                    asset.setStatus("FULLY_DEPRECIATED");
                }
                assetRepository.save(asset);
            }
        }
        return entry;
    }

    @Transactional
    public FixedAsset dispose(Long companyId, Long assetId, LocalDate date) {
        FixedAsset a = assetRepository.findById(assetId)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Demirbaş bulunamadı: id=" + assetId));
        a.setStatus("DISPOSED");
        a.setDisposalDate(date != null ? date : LocalDate.now());
        // ileride: 252-257 kapama + 679/689 kâr-zarar fişi (Kısmi - dokümante)
        return assetRepository.save(a);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
