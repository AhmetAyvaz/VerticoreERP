package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.hr.PayrollPeriodStatus;
import com.serp.engine.PostingContext;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.LeaveRequestRepository;
import com.serp.repository.PayrollLineRepository;
import com.serp.repository.PayrollPeriodRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C (Aylık Bordro & Maaş
 * Tahakkuk Listesi). Tahakkuk formülleri ve Finans/Muhasebe Entegrasyonu için bkz. {@link
 * PayrollLine} sınıf yorumu.
 *
 * <p><b>SGK/Vergi hesabı (bkz. PROGRESS madde 131 - test.md LOGIC-13/GAP-09):</b> net sözleşme
 * modeli ({@code baseNetSalary} = çalışanın eline geçen net tutar) korunur ama artık
 * parametrik: {@code HR_SGK_CEILING} (SGK prime esas kazanç tavanı), {@code
 * HR_INCOME_TAX_BRACKETS} (progresif gelir vergisi dilimleri; boşsa düz {@code
 * HR_INCOME_TAX_RATE}), {@code HR_MIN_LIVING_ALLOWANCE} (AGİ / asgari ücret istisnası),
 * {@code HR_STAMP_TAX_RATE} (damga vergisi). Hesap {@link PayrollTaxCalculator}'da. Bordro
 * yevmiye fişi dengesi için SGK toplamı 360, vergi toplamı 361, net ödenecek 335, işveren
 * maliyeti 770 hesaplarına yansır ({@code employerCost = netPayable + sgkTotal + taxTotal}).
 */
@Service
public class PayrollService {

    private static final String SGK_RATE_PARAM = "HR_SGK_EMPLOYER_RATE";
    private static final String TAX_RATE_PARAM = "HR_INCOME_TAX_RATE";

    private final PayrollPeriodRepository payrollPeriodRepository;
    private final PayrollLineRepository payrollLineRepository;
    private final EmployeeRepository employeeRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveCalendarService leaveCalendarService;
    private final SystemParameterService systemParameterService;
    private final JournalPostingService journalPostingService;

    public PayrollService(
            PayrollPeriodRepository payrollPeriodRepository,
            PayrollLineRepository payrollLineRepository,
            EmployeeRepository employeeRepository,
            LeaveRequestRepository leaveRequestRepository,
            LeaveCalendarService leaveCalendarService,
            SystemParameterService systemParameterService,
            JournalPostingService journalPostingService) {
        this.payrollPeriodRepository = payrollPeriodRepository;
        this.payrollLineRepository = payrollLineRepository;
        this.employeeRepository = employeeRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveCalendarService = leaveCalendarService;
        this.systemParameterService = systemParameterService;
        this.journalPostingService = journalPostingService;
    }

    public List<PayrollPeriod> listPeriods(Long companyId) {
        return payrollPeriodRepository.findByCompanyId(companyId);
    }

    public List<PayrollLine> linesForPeriod(Long periodId) {
        return payrollLineRepository.findByPayrollPeriodId(periodId);
    }

    /** bkz. GÖREV bölüm 3.C - bir dönem (yıl+ay) için, o an AKTİF olan (bkz. {@link
     * EmployeeStatus#ACTIVE} - "Pasif personeller bordro hesaplamalarına otomatik dahil
     * edilmez") tüm personel için satır oluşturur/YENİDEN HESAPLAR. Zaten POSTED_TO_FINANCE
     * bir dönem YENİDEN oluşturulamaz (mükerrer kayıt guard'ı - bkz. {@link #postToFinance}). */
    @Transactional
    public PayrollPeriod generatePeriod(Long companyId, int year, int month) {
        PayrollPeriod period = payrollPeriodRepository
                .findByCompanyIdAndPeriodYearAndPeriodMonth(companyId, year, month)
                .orElseGet(() -> {
                    PayrollPeriod p = new PayrollPeriod();
                    p.setCompanyId(companyId);
                    p.setPeriodYear(year);
                    p.setPeriodMonth(month);
                    p.setStatus(PayrollPeriodStatus.DRAFT);
                    p.setCreatedAt(LocalDateTime.now());
                    return payrollPeriodRepository.save(p);
                });
        if (period.getStatus() == PayrollPeriodStatus.POSTED_TO_FINANCE) {
            throw new BusinessRuleViolationException("Bu dönem zaten Finansa tahakkuk ettirildi - yeniden oluşturulamaz");
        }

        payrollLineRepository.deleteByPayrollPeriodId(period.getId());

        YearMonth ym = YearMonth.of(year, month);
        LocalDate periodStart = ym.atDay(1);
        LocalDate periodEnd = ym.atEndOfMonth();

        List<Employee> activeEmployees = employeeRepository.findByCompanyId(companyId).stream()
                .filter(e -> e.getStatus() == EmployeeStatus.ACTIVE)
                .filter(e -> !e.getHireDate().isAfter(periodEnd))
                .toList();

        for (Employee employee : activeEmployees) {
            PayrollLine line = new PayrollLine();
            line.setPayrollPeriodId(period.getId());
            line.setEmployeeId(employee.getId());
            line.setNetSalary(employee.getBaseNetSalary());
            line.setMissingDayDeduction(missingDayDeduction(employee, periodStart, periodEnd));
            recalculateLine(companyId, line);
            payrollLineRepository.save(line);
        }
        return period;
    }

    /** bkz. {@link PayrollLine} sınıf yorumu - "Tahakkuk Formülü". Satır kullanıcı tarafından
     * (Ek Mesai/Prim, Avans Kesintisi) düzenlendikten SONRA da yeniden çağrılabilir. */
    @Transactional
    public PayrollLine recalculateLine(Long companyId, PayrollLine line) {
        // bkz. PROGRESS madde 131 (test.md BUG-05 / LOGIC-13 / GAP-09) - parametreler güvenli
        // okunur (virgül/boş → varsayılan, 500 yok); SGK tavanı + progresif gelir vergisi +
        // AGİ + damga vergisi parametrik.
        BigDecimal sgkEmployerRate = PayrollTaxCalculator.safeDecimal(
                systemParameterService.getString(companyId, SGK_RATE_PARAM, "22.5"), new BigDecimal("22.5"));
        BigDecimal sgkEmployeeRate = PayrollTaxCalculator.safeDecimal(
                systemParameterService.getString(companyId, "HR_SGK_EMPLOYEE_RATE", "15"), new BigDecimal("15"));
        BigDecimal flatTaxRate = PayrollTaxCalculator.safeDecimal(
                systemParameterService.getString(companyId, TAX_RATE_PARAM, "15"), new BigDecimal("15"));
        BigDecimal sgkCeiling = PayrollTaxCalculator.safeDecimal(
                systemParameterService.getString(companyId, "HR_SGK_CEILING", "0"), BigDecimal.ZERO);
        BigDecimal stampTaxRate = PayrollTaxCalculator.safeDecimal(
                systemParameterService.getString(companyId, "HR_STAMP_TAX_RATE", "0"), BigDecimal.ZERO);
        BigDecimal agi = PayrollTaxCalculator.safeDecimal(
                systemParameterService.getString(companyId, "HR_MIN_LIVING_ALLOWANCE", "0"), BigDecimal.ZERO);
        String brackets = systemParameterService.getString(companyId, "HR_INCOME_TAX_BRACKETS", "");

        BigDecimal grossBase = nz(line.getNetSalary()).add(nz(line.getOvertimeBonus()));
        PayrollTaxCalculator.Result tax = PayrollTaxCalculator.compute(
                grossBase, sgkEmployerRate, sgkEmployeeRate, sgkCeiling, brackets, flatTaxRate, agi, stampTaxRate);
        BigDecimal sgkEmployer = tax.sgkTotal();
        BigDecimal taxWithholding = tax.taxTotal();
        line.setSgkEmployer(sgkEmployer);
        line.setTaxWithholding(taxWithholding);

        // bkz. GÖREV bölüm 3.C "Tahakkuk Formülü" - "Ödenecek Net Tutar = Net Maaş + Ek Mesai +
        // Prim - Avans Kesintisi - Eksik Gün Kesintisi".
        BigDecimal netPayable = grossBase.subtract(nz(line.getAdvanceDeduction())).subtract(nz(line.getMissingDayDeduction()));
        line.setNetPayable(netPayable);

        // bkz. PayrollLine sınıf yorumu - "Muhasebesel Denge Düzeltmesi": GÖREV'in "Brüt
        // İşveren Maliyeti = Net Maaş + SGK + Vergi" formülü LİTERAL uygulanırsa (Avans/Eksik
        // Gün kesintilerini SAYMAZSA) "[⚡ Finansa Tahakkuk Ettir]"in ürettiği Yevmiye Fişi
        // DENGESİZ olurdu (Borç ≠ Alacak - izole ortamda gerçek veriyle doğrulanan bir hata,
        // bkz. PROGRESS.md) - Avans zaten ÖNCEDEN ödenmiş bir tutar, Eksik Gün ise HİÇ
        // ödenmeyecek bir tutar olduğundan ikisi de "bu dönem GERÇEKTEN işverene mal olan"
        // tutarın DIŞINDADIR. Bu yüzden İşveren Maliyeti, GÖREV'in formülündeki gibi Net Maaş
        // üzerinden DEĞİL, fiilen ÖDENECEK NET TUTAR üzerinden hesaplanır - bu, hem GÖREV'in
        // "gerçek maliyet" niyetiyle TUTARLI hem de Yevmiye Fişi'ni YAPISAL olarak dengeler
        // (Borç 770.01 = Alacak 335.01 + 361.01 + 360.01, HER ZAMAN, ayrı bir "Avans/Eksik Gün"
        // muhasebe kaydına GEREK KALMADAN).
        BigDecimal employerCost = netPayable.add(sgkEmployer).add(taxWithholding);
        line.setEmployerCost(employerCost);
        return line;
    }

    @Transactional
    public PayrollLine updateLine(Long companyId, Long lineId, BigDecimal overtimeBonus, BigDecimal advanceDeduction) {
        PayrollLine line = payrollLineRepository.findById(lineId).orElseThrow(() -> new IllegalArgumentException("Bordro satiri bulunamadi: id=" + lineId));
        line.setOvertimeBonus(overtimeBonus == null ? BigDecimal.ZERO : overtimeBonus);
        line.setAdvanceDeduction(advanceDeduction == null ? BigDecimal.ZERO : advanceDeduction);
        recalculateLine(companyId, line);
        return payrollLineRepository.save(line);
    }

    /** bkz. GÖREV bölüm 3.B "Bordro Etkisi" - "ONAYLANDI statüsüne alınan Ücretsiz İzin veya
     * Raporlu izinler, ilgili ayın Bordro ekranına Eksik Gün Kesintisi olarak otomatik
     * aktarılır." Günlük kesinti tutarı {@code baseNetSalary / 30} (Türkiye bordro pratiğinde
     * yerleşik "30 günlük ay" konvansiyonu) ile yaklaşık hesaplanır. */
    private BigDecimal missingDayDeduction(Employee employee, LocalDate periodStart, LocalDate periodEnd) {
        List<LeaveRequest> overlapping = leaveRequestRepository.findOverlapping(employee.getId(), LeaveStatus.ONAYLANDI, periodStart, periodEnd);
        // bkz. PROGRESS madde 131 (test.md LOGIC-14) - eksik gün kesintisi YARATAN izin türleri
        // artık parametrik (HR_UNPAID_LEAVE_TYPES). Varsayılan: UCRETSIZ + HASTALIK_RAPORU
        // (ücretli izinler kesinti YARATMAZ - opt-in model korunur).
        java.util.Set<String> unpaidTypes = java.util.Arrays.stream(
                        systemParameterService.getString(employee.getCompanyId(), "HR_UNPAID_LEAVE_TYPES",
                                "UCRETSIZ,HASTALIK_RAPORU").split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(java.util.stream.Collectors.toSet());
        BigDecimal missingDays = overlapping.stream()
                // bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master
                // prompt - leaveType artık Java enum değil, master_data_items (HR_LEAVE_TYPE,
                // bkz. V49) tarafından beslenen bir kod (String); bu iki literal kod BİLİNÇLİ
                // olarak eski enum adlarının AYNISI (veri taşıma YOK) - admin'in Kurulum
                // ekranından eklediği YENİ izin türleri (bu iki kodun DIŞINDA) eksik gün
                // kesintisi TETİKLEMEZ (mevcut, DEĞİŞTİRİLMEYEN davranış).
                .filter(lr -> lr.getLeaveType() != null && unpaidTypes.contains(lr.getLeaveType()))
                .map(lr -> clampToPeriod(lr, periodStart, periodEnd))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (missingDays.signum() == 0 || employee.getBaseNetSalary().signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal dailyRate = employee.getBaseNetSalary().divide(BigDecimal.valueOf(30), 4, RoundingMode.HALF_UP);
        return dailyRate.multiply(missingDays).setScale(2, RoundingMode.HALF_UP);
    }

    /** Bir izin talebinin dönemle KESİŞEN kısmının net gün sayısı (izin dönemin dışına
     * taşıyorsa yalnızca dönem içindeki kısım sayılır). */
    private BigDecimal clampToPeriod(LeaveRequest lr, LocalDate periodStart, LocalDate periodEnd) {
        LocalDate effectiveStart = lr.getStartDate().isBefore(periodStart) ? periodStart : lr.getStartDate();
        LocalDate effectiveEnd = lr.getEndDate().isAfter(periodEnd) ? periodEnd : lr.getEndDate();
        if (effectiveEnd.isBefore(effectiveStart)) {
            return BigDecimal.ZERO;
        }
        // bkz. GÖREV bölüm 3.B "Net İzin Gün Sayısı" ilkesiyle TUTARLI - kesinti de hafta
        // sonu/tatil düşülmüş net gün üzerinden hesaplanır.
        return leaveCalendarService.netWorkingDays(lr.getCompanyId(), effectiveStart, effectiveEnd);
    }

    /** bkz. GÖREV bölüm 3.C "[⚡ Finansa Tahakkuk Ettir] Buton Mimarisi". */
    @Transactional
    public PayrollPeriod postToFinance(Long companyId, Long periodId, Long actingUserId) {
        PayrollPeriod period = payrollPeriodRepository.findById(periodId).orElseThrow(() -> new IllegalArgumentException("Bordro donemi bulunamadi: id=" + periodId));
        if (!companyId.equals(period.getCompanyId())) {
            throw new IllegalArgumentException("Bordro donemi bulunamadi: id=" + periodId);
        }
        if (period.getStatus() == PayrollPeriodStatus.POSTED_TO_FINANCE) {
            throw new BusinessRuleViolationException("Bu dönem zaten Finansa tahakkuk ettirilmiş (mükerrer kayıt engellendi)");
        }
        List<PayrollLine> lines = payrollLineRepository.findByPayrollPeriodId(periodId);
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("Bu dönemde bordro satırı yok - önce dönemi oluşturun");
        }

        BigDecimal totalNetPayable = lines.stream().map(PayrollLine::getNetPayable).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalSgk = lines.stream().map(PayrollLine::getSgkEmployer).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalTax = lines.stream().map(PayrollLine::getTaxWithholding).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalEmployerCost = lines.stream().map(PayrollLine::getEmployerCost).reduce(BigDecimal.ZERO, BigDecimal::add);

        // bkz. AUDIT_REPORT.md bulgu 1.3/2.2 - "PayrollService Muhasebe Kilit Kontrolünü ve
        // Parametrik Hesap Planını Tamamen Bypass Ediyor": eskiden burada `JournalEntry`
        // DOĞRUDAN inşa edilip kaydediliyordu - ne AccountingPeriodLockService (kapalı
        // dönem koruması) ne de PostingRuleEngine (Kontrol Paneli'nden yönetilebilir hesap
        // kodları) devreye giriyordu. Artık TÜM diğer modüllerle AYNI merkezi
        // JournalPostingService kullanılıyor (bkz. V59 migration - HR_PAYROLL_POSTED kuralı,
        // 770.01/335.01/361.01/360.01 artık /accounting/posting-rules ekranından
        // değiştirilebilir). bkz. PROGRESS madde 131 (test.md CODE-04) - PostingContext'in 4
        // genel tutar alanının bordro tutarlarına eşlenmesi artık isimli bir istekle
        // ({@link PostingContext#ofPayroll}) TEK yerde yapılır.
        PostingContext context = PostingContext.ofPayroll(new PostingContext.PayrollPostingRequest(
                companyId,
                PostingEventType.HR_PAYROLL_POSTED,
                period.getId(),
                totalEmployerCost,
                totalSgk,
                totalNetPayable,
                totalTax,
                YearMonth.of(period.getPeriodYear(), period.getPeriodMonth()).atEndOfMonth(),
                actingUserId,
                "Toplu Maaş Tahakkuk Fişi (" + period.getPeriodYear() + "-" + String.format("%02d", period.getPeriodMonth()) + ")"));
        JournalEntry saved = journalPostingService.post(context);

        period.setStatus(PayrollPeriodStatus.POSTED_TO_FINANCE);
        period.setPostedJournalEntryId(saved.getId());
        period.setPostedAt(LocalDateTime.now());
        return payrollPeriodRepository.save(period);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
