package com.serp.service.edefter;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.AccountingPeriodStatus;
import com.serp.domain.edefter.EdefterEnums.SignatureMethod;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.AuditLogService;
import com.serp.service.SystemParameterService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 3 - spec §3-6. e-Defter dönem modeli.
 *
 * <ul>
 *   <li>Bir mali yıl için e-Defter etkinleştirildiğinde <b>12 AYLIK</b> dönem üretir (spec §3.1
 *       - QUARTERLY YOKTUR).</li>
 *   <li>{@code upload_preference} (MONTHLY / TAX_PERIOD_BASED) AYRI bir kavramdır (spec §3.2) -
 *       dönemin aylık olmasını değiştirmez.</li>
 *   <li>Tercih değişikliği "ilk XML üretildiğinde sonsuza kilitlenir" KURALINI KULLANMAZ (spec
 *       §3.3) - {@code PREFERENCE_CHANGE_WINDOW} kuralına ve dönem durumlarına göre karar verir.</li>
 *   <li>{@code accounting_period_status} (muhasebe kapanışı) FiscalYear + {@code ACCT_LOCK_DATE}
 *       parametresinden TÜRETİLİR; {@code edefter_lock_status}'tan (spec §6) AYRIdır.</li>
 * </ul>
 */
@Service
public class EdefterPeriodService {

    private final EdefterPeriodRepository periodRepository;
    private final FiscalYearRepository fiscalYearRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final EdefterDeadlineRuleProvider deadlineProvider;
    private final EdefterTechnicalRuleProvider ruleProvider;
    private final SystemParameterService systemParameterService;
    private final AuditLogService auditLogService;

    public EdefterPeriodService(
            EdefterPeriodRepository periodRepository,
            FiscalYearRepository fiscalYearRepository,
            JournalEntryRepository journalEntryRepository,
            EdefterDeadlineRuleProvider deadlineProvider,
            EdefterTechnicalRuleProvider ruleProvider,
            SystemParameterService systemParameterService,
            AuditLogService auditLogService) {
        this.periodRepository = periodRepository;
        this.fiscalYearRepository = fiscalYearRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.deadlineProvider = deadlineProvider;
        this.ruleProvider = ruleProvider;
        this.systemParameterService = systemParameterService;
        this.auditLogService = auditLogService;
    }

    // ── etkinleştirme + dönem üretimi ────────────────────────────────────────

    @Transactional
    public List<EdefterPeriod> enableEdefter(Long companyId, Long userId, Long fiscalYearId,
            LocalDate edefterStartDate, UploadPreference uploadPreference, SignatureMethod signatureMethod) {
        FiscalYear fy = ownedFiscalYear(companyId, fiscalYearId);
        if (uploadPreference == null) {
            throw EdefterException.badRequest("UPLOAD_PREFERENCE_REQUIRED", "Yükleme tercihi (MONTHLY / TAX_PERIOD_BASED) zorunludur.");
        }

        fy.setEdefterEnabled(true);
        fy.setEdefterStartDate(edefterStartDate != null ? edefterStartDate : fy.getStartDate());
        fy.setUploadPreference(uploadPreference);
        fy.setPreferenceEffectiveDate(fy.getEdefterStartDate());
        fy.setPreferenceRuleVersion(ruleProvider.versionLabel(companyId, "PREFERENCE_CHANGE_WINDOW", LocalDate.now()));
        fy.setSignatureMethod(signatureMethod);
        fy.setTechnicalRuleVersion(ruleProvider.versionLabel(companyId, "XSD_VERSION", LocalDate.now()));
        fiscalYearRepository.save(fy);

        List<EdefterPeriod> existing = periodRepository.findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(companyId, fiscalYearId);
        if (!existing.isEmpty()) {
            // idempotent - zaten üretilmiş; deadline'ları güncelle ve dön.
            existing.forEach(this::applyDeadline);
            periodRepository.saveAll(existing);
            return existing;
        }

        List<EdefterPeriod> created = new ArrayList<>();
        int year = fy.getYear() != null ? fy.getYear() : fy.getStartDate().getYear();
        for (int month = 1; month <= 12; month++) {
            LocalDate start = LocalDate.of(year, month, 1);
            LocalDate end = start.withDayOfMonth(start.lengthOfMonth());
            EdefterPeriod p = new EdefterPeriod();
            p.setCompanyId(companyId);
            p.setFiscalYearId(fiscalYearId);
            p.setPeriodYear(year);
            p.setPeriodMonth(month);
            p.setStartDate(start);
            p.setEndDate(end);
            applyDeadline(p);
            p.setTechnicalRuleVersion(fy.getTechnicalRuleVersion());
            created.add(p);
        }
        List<EdefterPeriod> saved = periodRepository.saveAll(created);
        auditLogService.edefter(AuditSeverity.INFO, companyId, "EDEFTER_ENABLED",
                "Mali yıl " + year + " için e-Defter etkinleştirildi (12 aylık dönem, tercih: " + uploadPreference + ")",
                "FiscalYear", fiscalYearId, userId, "ENABLE", null, null, null, null);
        return saved;
    }

    private void applyDeadline(EdefterPeriod p) {
        String taxpayerType = systemParameterService.getString(p.getCompanyId(), "EDEFTER_TAXPAYER_TYPE", "CORPORATE");
        FiscalYear fy = fiscalYearRepository.findById(p.getFiscalYearId()).orElseThrow();
        UploadPreference pref = fy.getUploadPreference() == null ? UploadPreference.MONTHLY : fy.getUploadPreference();
        var d = deadlineProvider.compute(p.getCompanyId(), taxpayerType, pref, p.getEndDate(), fy.getEndDate());
        p.setSubmissionDeadline(d.deadline());
        p.setDeadlineRuleVersion(d.ruleVersion());
    }

    // ── tercih değişikliği (spec §3.3) ──────────────────────────────────────

    @Transactional
    public FiscalYear changeUploadPreference(Long companyId, Long userId, Long fiscalYearId,
            UploadPreference newPreference, LocalDate effectiveDate) {
        FiscalYear fy = ownedFiscalYear(companyId, fiscalYearId);
        if (!Boolean.TRUE.equals(fy.getEdefterEnabled())) {
            throw EdefterException.conflict("EDEFTER_NOT_ENABLED", "Bu mali yıl için e-Defter etkin değil.");
        }
        if (newPreference == fy.getUploadPreference()) {
            return fy;
        }
        // (a) Herhangi bir dönem numaralandırılmış/kilitliyse tercih değiştirilemez.
        boolean anyLocked = periodRepository
                .findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(companyId, fiscalYearId).stream()
                .anyMatch(p -> p.getStatus().isJournalHardLocked());
        if (anyLocked) {
            throw EdefterException.conflict("PREFERENCE_CHANGE_NOT_ALLOWED",
                    "En az bir dönem numaralandırılmış/kilitli - yükleme tercihi artık değiştirilemez.");
        }
        // (b) Mevzuat penceresi (PREFERENCE_CHANGE_WINDOW kuralından - spec §1.1, hard-code YOK).
        var window = ruleProvider.value(companyId, "PREFERENCE_CHANGE_WINDOW", LocalDate.now());
        int untilMonth = window.path("allowedUntilMonth").asInt(1);
        int untilDay = window.path("allowedUntilDay").asInt(31);
        int year = fy.getYear() != null ? fy.getYear() : fy.getStartDate().getYear();
        LocalDate windowEnd = LocalDate.of(year, untilMonth, 1);
        windowEnd = windowEnd.withDayOfMonth(Math.min(untilDay, windowEnd.lengthOfMonth()));
        if (LocalDate.now().isAfter(windowEnd)) {
            throw EdefterException.conflict("PREFERENCE_CHANGE_WINDOW_CLOSED",
                    "Yükleme tercihi değişikliği için mevzuat penceresi kapandı (son: " + windowEnd + ").");
        }

        UploadPreference old = fy.getUploadPreference();
        fy.setUploadPreference(newPreference);
        fy.setPreferenceEffectiveDate(effectiveDate != null ? effectiveDate : LocalDate.now());
        FiscalYear saved = fiscalYearRepository.save(fy);

        // deadline'lar tercihe bağlı → yeniden hesapla.
        List<EdefterPeriod> periods = periodRepository.findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(companyId, fiscalYearId);
        periods.forEach(this::applyDeadline);
        periodRepository.saveAll(periods);

        auditLogService.edefter(AuditSeverity.WARNING, companyId, "EDEFTER_PREFERENCE_CHANGED",
                "Yükleme tercihi " + old + " → " + newPreference + " (geçerlilik: " + fy.getPreferenceEffectiveDate() + ")",
                "FiscalYear", fiscalYearId, userId, "PREFERENCE_CHANGE", String.valueOf(old), String.valueOf(newPreference), null, null);
        return saved;
    }

    /** Mevzuat penceresi + kilit durumuna göre tercih değiştirilebilir mi? (UI için). */
    @Transactional(readOnly = true)
    public boolean isPreferenceChangeAllowed(Long companyId, Long fiscalYearId) {
        try {
            FiscalYear fy = ownedFiscalYear(companyId, fiscalYearId);
            if (!Boolean.TRUE.equals(fy.getEdefterEnabled())) {
                return false;
            }
            boolean anyLocked = periodRepository
                    .findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(companyId, fiscalYearId).stream()
                    .anyMatch(p -> p.getStatus().isJournalHardLocked());
            if (anyLocked) {
                return false;
            }
            var window = ruleProvider.value(companyId, "PREFERENCE_CHANGE_WINDOW", LocalDate.now());
            int y = fy.getYear() != null ? fy.getYear() : fy.getStartDate().getYear();
            LocalDate windowEnd = LocalDate.of(y, window.path("allowedUntilMonth").asInt(1), 1);
            windowEnd = windowEnd.withDayOfMonth(Math.min(window.path("allowedUntilDay").asInt(31), windowEnd.lengthOfMonth()));
            return !LocalDate.now().isAfter(windowEnd);
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ── listeleme + rollup ──────────────────────────────────────────────────

    /** Kilitlenmemiş dönemlerin son tarihi, geçerli DEADLINE_FORMULA sürümünden eskiyse yeniden hesaplanır. */
    @Transactional
    public List<EdefterPeriod> listPeriods(Long companyId, Long fiscalYearId) {
        List<EdefterPeriod> periods = periodRepository.findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(companyId, fiscalYearId);
        periods.stream()
                .filter(p -> !p.getStatus().isJournalHardLocked())
                .filter(p -> !ruleProvider.versionLabel(companyId, "DEADLINE_FORMULA", p.getEndDate()).equals(p.getDeadlineRuleVersion()))
                .forEach(this::applyDeadline);
        return periods;
    }

    @Transactional(readOnly = true)
    public EdefterPeriod getPeriod(Long companyId, Long periodId) {
        return periodRepository.findByIdAndCompanyId(periodId, companyId)
                .orElseThrow(() -> EdefterException.notFound("PERIOD_NOT_FOUND", "e-Defter dönemi bulunamadı: " + periodId));
    }

    /** Dönemin e-Defter kapsamındaki fiş sayısı + Borç/Alacak toplamları + muhasebe kapanış
     * durumunu yeniden hesaplar. Numaralandırmadan ÖNCE her görüntülemede güncel tutulabilir;
     * LOCKED sonrası dokunulmaz. */
    @Transactional
    public EdefterPeriod recomputeRollups(Long companyId, Long periodId) {
        EdefterPeriod p = getPeriod(companyId, periodId);
        if (p.getStatus().isJournalHardLocked()) {
            return p; // kilitli - snapshot dondurulmuş
        }
        List<JournalEntry> entries = journalEntryRepository
                .findByCompanyIdAndEntryDateBetweenOrderByEntryDateAscIdAsc(companyId, p.getStartDate(), p.getEndDate())
                .stream()
                .filter(e -> e.getStatus() == JournalStatus.POSTED && !Boolean.TRUE.equals(e.getIsDeleted()))
                .toList();
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (JournalEntry e : entries) {
            for (JournalEntryLine l : e.getLines()) {
                debit = debit.add(l.getDebit() == null ? BigDecimal.ZERO : l.getDebit());
                credit = credit.add(l.getCredit() == null ? BigDecimal.ZERO : l.getCredit());
            }
        }
        p.setJournalEntryCount(entries.size());
        p.setTotalDebit(debit);
        p.setTotalCredit(credit);
        p.setAccountingPeriodStatus(deriveAccountingStatus(companyId, p));
        p.setUpdatedAt(LocalDateTime.now());
        return periodRepository.save(p);
    }

    private AccountingPeriodStatus deriveAccountingStatus(Long companyId, EdefterPeriod p) {
        FiscalYear fy = fiscalYearRepository.findById(p.getFiscalYearId()).orElse(null);
        if (fy != null && fy.getStatus() == FiscalYearStatus.LOCKED) {
            return AccountingPeriodStatus.LOCKED;
        }
        if (fy != null && fy.getStatus() == FiscalYearStatus.CLOSED) {
            return AccountingPeriodStatus.CLOSED;
        }
        String lockDateStr = systemParameterService.getString(companyId, "ACCT_LOCK_DATE", null);
        if (lockDateStr != null && !lockDateStr.isBlank()) {
            LocalDate lockDate = LocalDate.parse(lockDateStr);
            if (!p.getEndDate().isAfter(lockDate)) {
                return AccountingPeriodStatus.CLOSED;
            }
        }
        return AccountingPeriodStatus.OPEN;
    }

    private FiscalYear ownedFiscalYear(Long companyId, Long fiscalYearId) {
        return fiscalYearRepository.findById(fiscalYearId)
                .filter(fy -> companyId.equals(fy.getCompanyId()))
                .orElseThrow(() -> EdefterException.notFound("FISCAL_YEAR_NOT_FOUND", "Mali yıl bulunamadı: " + fiscalYearId));
    }
}
