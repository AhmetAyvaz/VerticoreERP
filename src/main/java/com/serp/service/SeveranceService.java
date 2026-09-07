package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.SeveranceCalculation;
import com.serp.engine.PostingContext;
import com.serp.domain.parameter.ScopeContext;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.SeveranceCalculationRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-017]) - Kıdem & İhbar Tazminatı hesaplama.
 * <ul>
 *   <li><b>Kıdem</b> (1475 s. Kanun m.14): her tam hizmet yılı için 30 günlük <i>giydirilmiş</i>
 *       brüt ücret + artık süre için orantı; yıllık <b>tavan</b> ({@code HR_SEVERANCE_CEILING})
 *       kontrollü; yalnızca <b>damga vergisine</b> tabi (gelir vergisinden istisna - GVK m.25).</li>
 *   <li><b>İhbar</b> (4857 s. Kanun m.17): kıdeme göre 2/4/6/8 haftalık brüt ücret; <b>gelir +
 *       damga vergisine</b> tabi.</li>
 *   <li><b>Kullanılmayan yıllık izin</b> (4857 m.59): brüt yevmiye × gün; gelir + damga vergisi.</li>
 * </ul>
 */
@Service
public class SeveranceService {

    /** bkz. test.md HC-15 - HR_STAMP_TAX_RATE parametresi yoksa kullanılan yasal varsayılan (yüzde). */
    private static final BigDecimal DEFAULT_STAMP_RATE_PCT = new BigDecimal("0.759");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final SeveranceCalculationRepository severanceRepository;
    private final EmployeeRepository employeeRepository;
    private final ParameterResolver parameterResolver;
    private final JournalPostingService journalPostingService;

    public SeveranceService(
            SeveranceCalculationRepository severanceRepository,
            EmployeeRepository employeeRepository,
            ParameterResolver parameterResolver,
            JournalPostingService journalPostingService) {
        this.severanceRepository = severanceRepository;
        this.employeeRepository = employeeRepository;
        this.parameterResolver = parameterResolver;
        this.journalPostingService = journalPostingService;
    }

    /** bkz. test.md FP-01 FAZ 3 - eski {@code payroll_parameter_versions.effectiveValue} davranış-korumalı karşılığı. */
    private java.util.Optional<String> effectiveParam(Long companyId, String key, LocalDate at) {
        return parameterResolver.resolveScopedOnly(companyId, key, ScopeContext.company(), at);
    }

    public record Request(
            Long employeeId, LocalDate exitDate, String exitReason,
            BigDecimal grossWageBase, boolean includeSeverance, boolean includeNotice,
            Integer unusedLeaveDays) {}

    public List<SeveranceCalculation> list(Long companyId) {
        return severanceRepository.findByCompanyIdOrderByCalcDateDesc(companyId);
    }

    /** Hesaplar ve DRAFT olarak kaydeder (yevmiye ÜRETMEZ). */
    @Transactional
    public SeveranceCalculation calculate(Long companyId, Long userId, Request req) {
        Employee emp = employeeRepository.findById(req.employeeId())
                .filter(e -> companyId.equals(e.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Personel bulunamadi: id=" + req.employeeId()));

        LocalDate hire = emp.getHireDate();
        LocalDate exit = req.exitDate() != null ? req.exitDate()
                : (emp.getTerminationDate() != null ? emp.getTerminationDate() : LocalDate.now());
        if (exit.isBefore(hire)) {
            throw new BusinessRuleViolationException("Çıkış tarihi işe giriş tarihinden önce olamaz");
        }
        Period svc = Period.between(hire, exit);
        long totalDays = ChronoUnit.DAYS.between(hire, exit);

        BigDecimal monthlyGross = req.grossWageBase() != null && req.grossWageBase().signum() > 0
                ? req.grossWageBase()
                : (emp.getGrossSalary() != null && emp.getGrossSalary().signum() > 0
                        ? emp.getGrossSalary() : emp.getBaseNetSalary());
        BigDecimal ceiling = effectiveParam(companyId, "HR_SEVERANCE_CEILING", exit)
                .map(v -> PayrollTaxCalculator.safeDecimal(v, BigDecimal.ZERO))
                .orElse(BigDecimal.ZERO);
        BigDecimal cappedGross = (ceiling.signum() > 0) ? monthlyGross.min(ceiling) : monthlyGross;
        BigDecimal dailyWage = monthlyGross.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);

        // bkz. test.md HC-15 - gelir vergisi artan oranlı (HR_INCOME_TAX_BRACKETS), damga oranı
        // parametrik (HR_STAMP_TAX_RATE %). Kıdem tavanı gibi effective-date'li okunur.
        String incomeTaxBrackets = effectiveParam(companyId, "HR_INCOME_TAX_BRACKETS", exit)
                .orElse(null);
        BigDecimal stampRate = effectiveParam(companyId, "HR_STAMP_TAX_RATE", exit)
                .map(v -> PayrollTaxCalculator.safeDecimal(v, DEFAULT_STAMP_RATE_PCT))
                .orElse(DEFAULT_STAMP_RATE_PCT)
                .divide(HUNDRED, 8, RoundingMode.HALF_UP);

        SeveranceCalculation s = new SeveranceCalculation();
        s.setCompanyId(companyId);
        s.setEmployeeId(emp.getId());
        s.setCalcDate(LocalDate.now());
        s.setHireDate(hire);
        s.setExitDate(exit);
        s.setExitReason(req.exitReason());
        s.setServiceYears(svc.getYears());
        s.setServiceMonths(svc.getMonths());
        s.setServiceDays(svc.getDays());
        s.setGrossWageBase(monthlyGross);
        s.setDailyWage(dailyWage);
        s.setSeveranceCeiling(ceiling);

        // ── Kıdem tazminatı (yalnızca damga vergisi - GVK m.25 gelir vergisinden istisna) ──
        if (req.includeSeverance() && totalDays >= 365) {
            BigDecimal years = BigDecimal.valueOf(totalDays)
                    .divide(BigDecimal.valueOf(365), 6, RoundingMode.HALF_UP);
            BigDecimal severanceGross = cappedGross.multiply(years).setScale(2, RoundingMode.HALF_UP);
            BigDecimal stamp = severanceGross.multiply(stampRate).setScale(2, RoundingMode.HALF_UP);
            s.setSeveranceGross(severanceGross);
            s.setSeveranceStampTax(stamp);
            s.setSeveranceNet(severanceGross.subtract(stamp));
        }

        // ── İhbar tazminatı + kullanılmayan yıllık izin: gelir + damga vergisi ──
        // bkz. test.md HC-15 - gelir vergisi ARTAN ORANLI. Kümülatif yıllık matrah taşınmadığından
        // ihbar ve izin kalemleri üst üste yığılır: izin vergisi = f(ihbar+izin) - f(ihbar).
        BigDecimal noticeGross = BigDecimal.ZERO;
        if (req.includeNotice()) {
            int weeks = noticeWeeks(totalDays);
            s.setNoticeWeeks(weeks);
            noticeGross = dailyWage.multiply(BigDecimal.valueOf(7L * weeks)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal incomeTax = LegalPayrollEngine.progressiveIncomeTax(noticeGross, incomeTaxBrackets);
            BigDecimal stamp = noticeGross.multiply(stampRate).setScale(2, RoundingMode.HALF_UP);
            s.setNoticeGross(noticeGross);
            s.setNoticeIncomeTax(incomeTax);
            s.setNoticeStampTax(stamp);
            s.setNoticeNet(noticeGross.subtract(incomeTax).subtract(stamp));
        }

        int leaveDays = req.unusedLeaveDays() == null ? 0 : Math.max(0, req.unusedLeaveDays());
        if (leaveDays > 0) {
            BigDecimal leaveGross = dailyWage.multiply(BigDecimal.valueOf(leaveDays)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal incomeTax = LegalPayrollEngine.progressiveIncomeTax(noticeGross.add(leaveGross), incomeTaxBrackets)
                    .subtract(LegalPayrollEngine.progressiveIncomeTax(noticeGross, incomeTaxBrackets))
                    .max(BigDecimal.ZERO);
            BigDecimal stamp = leaveGross.multiply(stampRate).setScale(2, RoundingMode.HALF_UP);
            s.setUnusedLeaveDays(leaveDays);
            s.setUnusedLeaveGross(leaveGross);
            s.setUnusedLeaveNet(leaveGross.subtract(incomeTax).subtract(stamp));
        }

        s.setTotalNet(s.getSeveranceNet().add(s.getNoticeNet()).add(s.getUnusedLeaveNet()));
        s.setStatus("DRAFT");
        s.setCreatedAt(LocalDateTime.now());
        s.setCreatedBy(userId);
        return severanceRepository.save(s);
    }

    /** DRAFT bir hesabı yevmiyeye aktarır (SEVERANCE_POSTED). */
    @Transactional
    public SeveranceCalculation post(Long companyId, Long userId, Long id) {
        SeveranceCalculation s = severanceRepository.findById(id)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Tazminat hesabi bulunamadi: id=" + id));
        if ("POSTED".equals(s.getStatus())) {
            throw new BusinessRuleViolationException("Bu tazminat hesabı zaten finansa aktarıldı");
        }
        BigDecimal totalGross = s.getSeveranceGross().add(s.getNoticeGross()).add(s.getUnusedLeaveGross());
        BigDecimal totalTax = s.getSeveranceStampTax()
                .add(s.getNoticeIncomeTax()).add(s.getNoticeStampTax())
                .add(s.getUnusedLeaveGross().subtract(s.getUnusedLeaveNet()));
        BigDecimal totalNet = s.getTotalNet();

        PostingContext ctx = PostingContext.builder()
                .companyId(companyId)
                .eventType(PostingEventType.SEVERANCE_POSTED)
                .sourceDocumentId(s.getId())
                .netTotal(totalGross)
                .grandTotal(totalNet)
                .costTotal(totalTax)
                .entryDate(s.getExitDate())
                .createdBy(userId)
                .description("Kıdem/İhbar Tazminatı Tahakkuku - personel #" + s.getEmployeeId())
                .build();
        JournalEntry entry = journalPostingService.post(ctx);

        s.setPostedJournalEntryId(entry.getId());
        s.setStatus("POSTED");
        return severanceRepository.save(s);
    }

    private static int noticeWeeks(long totalDays) {
        if (totalDays < 183) return 2;        // < 6 ay
        if (totalDays < 548) return 4;        // 6 ay - 1,5 yıl
        if (totalDays < 1096) return 6;       // 1,5 - 3 yıl
        return 8;                             // > 3 yıl
    }
}
