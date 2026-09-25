package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.PostingSide;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import com.serp.domain.hr.PayrollItemDefinition;
import com.serp.domain.hr.PayrollItemType;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollLineItem;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.hr.PayrollPeriodStatus;
import com.serp.engine.PostingContext;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.LeaveRequestRepository;
import com.serp.domain.parameter.ScopeContext;
import com.serp.repository.PayrollItemDefinitionRepository;
import com.serp.repository.PayrollLineItemRepository;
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
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C + PROGRESS madde 132 FAZ A
 * ([TC-BORDRO-001/002/005/011]) - <b>YASAL brütten hesap</b> bordro motoru.
 *
 * <p>Hesap {@link LegalPayrollEngine}'de (GVK 61/63/94/103, 5510, 488 s. DVK): brütten SGK işçi
 * %14 + işsizlik %1, kümülatif artan-oranlı gelir vergisi, damga vergisi %0,759, asgari ücret
 * GV/DV istisnası, engellilik indirimi, BES otomatik katılım, fazla mesai %50/%100. Yıl-bazlı
 * parametreler {@link ParameterResolver} üzerinden {@code parameter_value} COMPANY tarih-dilimi
 * (asgari ücret / SGK tavanı / GV dilimleri yıl ortasında değişebildiğinden {@code valid_from}
 * bazlı); dilim yoksa {@link SystemParameterService}'e, o da yoksa kod varsayılanına düşülür.
 *
 * <p>Yevmiye fişi dengesi (bkz. {@link PayrollLine} sınıf yorumu) KORUNUR: 770.01 borç =
 * {@code employerCost}; 335.01 alacak = {@code netPayable}; 361.01 alacak = {@code sgkEmployer}
 * (artık TÜM SGK payı: işçi+işveren+işsizlik); 360.01 alacak = {@code taxWithholding} (gelir +
 * damga − asgari ücret istisnası + BES + icra + özel sigorta). {@code employerCost = netPayable
 * + sgkEmployer + taxWithholding} → fiş yapısal olarak dengeli.
 */
@Service
public class PayrollService {

    private final PayrollPeriodRepository payrollPeriodRepository;
    private final PayrollLineRepository payrollLineRepository;
    private final EmployeeRepository employeeRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveCalendarService leaveCalendarService;
    private final SystemParameterService systemParameterService;
    private final ParameterResolver parameterResolver;
    private final PayrollAttendanceService payrollAttendanceService;
    private final com.serp.repository.EmployeeGarnishmentRepository employeeGarnishmentRepository;
    private final JournalPostingService journalPostingService;
    private final PayrollItemDefinitionRepository payrollItemDefinitionRepository;
    private final PayrollLineItemRepository payrollLineItemRepository;
    private final PayrollAccountMappingResolverService payrollAccountMappingResolverService;
    private final PayrollJournalBuilder payrollJournalBuilder;
    private final com.serp.repository.JournalEntryRepository journalEntryRepository;
    private final ResilientJournalNumberService resilientJournalNumberService;
    private final JournalVoucherTypeResolver journalVoucherTypeResolver;
    private final AccountingPeriodLockService accountingPeriodLockService;

    public PayrollService(
            PayrollPeriodRepository payrollPeriodRepository,
            PayrollLineRepository payrollLineRepository,
            EmployeeRepository employeeRepository,
            LeaveRequestRepository leaveRequestRepository,
            LeaveCalendarService leaveCalendarService,
            SystemParameterService systemParameterService,
            ParameterResolver parameterResolver,
            PayrollAttendanceService payrollAttendanceService,
            com.serp.repository.EmployeeGarnishmentRepository employeeGarnishmentRepository,
            JournalPostingService journalPostingService,
            PayrollItemDefinitionRepository payrollItemDefinitionRepository,
            PayrollLineItemRepository payrollLineItemRepository,
            PayrollAccountMappingResolverService payrollAccountMappingResolverService,
            PayrollJournalBuilder payrollJournalBuilder,
            com.serp.repository.JournalEntryRepository journalEntryRepository,
            ResilientJournalNumberService resilientJournalNumberService,
            JournalVoucherTypeResolver journalVoucherTypeResolver,
            AccountingPeriodLockService accountingPeriodLockService) {
        this.employeeGarnishmentRepository = employeeGarnishmentRepository;
        this.payrollPeriodRepository = payrollPeriodRepository;
        this.payrollLineRepository = payrollLineRepository;
        this.employeeRepository = employeeRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveCalendarService = leaveCalendarService;
        this.systemParameterService = systemParameterService;
        this.parameterResolver = parameterResolver;
        this.payrollAttendanceService = payrollAttendanceService;
        this.journalPostingService = journalPostingService;
        this.payrollItemDefinitionRepository = payrollItemDefinitionRepository;
        this.payrollLineItemRepository = payrollLineItemRepository;
        this.payrollAccountMappingResolverService = payrollAccountMappingResolverService;
        this.payrollJournalBuilder = payrollJournalBuilder;
        this.journalEntryRepository = journalEntryRepository;
        this.resilientJournalNumberService = resilientJournalNumberService;
        this.journalVoucherTypeResolver = journalVoucherTypeResolver;
        this.accountingPeriodLockService = accountingPeriodLockService;
    }

    public List<PayrollPeriod> listPeriods(Long companyId) {
        return payrollPeriodRepository.findByCompanyId(companyId);
    }

    /** bkz. UI Standardizasyon turu (İK modülü Faz 1) - "Dönem Detayı" sayfası için tekil yükleme. */
    public PayrollPeriod getPeriod(Long companyId, Long id) {
        PayrollPeriod period = payrollPeriodRepository.findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Bordro dönemi bulunamadı: id=" + id));
        if (!companyId.equals(period.getCompanyId())) {
            throw new IllegalArgumentException("Bordro dönemi bulunamadı: id=" + id);
        }
        return period;
    }

    public List<PayrollLine> linesForPeriod(Long periodId) {
        return payrollLineRepository.findByPayrollPeriodId(periodId);
    }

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
            // bkz. [TC-PUANTAJ-001] - puantaj varsa eksik gün / mesai saatleri oradan; yoksa
            // onaylanmış ücretsiz/raporlu izinlerden (mevcut davranış).
            PayrollAttendanceService.Derived att = payrollAttendanceService.derive(companyId, period.getId(), employee.getId());
            if (att != null) {
                line.setMissingDays(att.missingDays());
                line.setMissingDayReasonCode(att.missingReasonCode());
                line.setOvertime50Hours(att.ot50Hours());
                line.setOvertime100Hours(att.ot100Hours());
            } else {
                // test.md IK-02 - puantaj yoksa onaylı ücretsiz izin/rapor günleri. Eskiden yalnızca bir kesinti
                // TUTARI yazılıyor, eksik gün SAYISI satıra hiç yazılmıyordu (çalışılan gün/SGK prim günü hep 30).
                line.setMissingDays(missingDaysFromLeaves(employee, periodStart, periodEnd));
            }
            recalculateLine(companyId, line, employee, period);
            payrollLineRepository.save(line);
        }
        return period;
    }

    /** {@link #recalculateLine(Long, PayrollLine, Employee, PayrollPeriod)} - satır üzerinden
     * çalışan/dönemi çözer (kullanıcı düzenlemesinden sonra çağrılır). */
    @Transactional
    public PayrollLine recalculateLine(Long companyId, PayrollLine line) {
        Employee employee = employeeRepository.findById(line.getEmployeeId())
                .orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + line.getEmployeeId()));
        PayrollPeriod period = payrollPeriodRepository.findById(line.getPayrollPeriodId())
                .orElseThrow(() -> new IllegalArgumentException("Bordro dönemi bulunamadı: id=" + line.getPayrollPeriodId()));
        return recalculateLine(companyId, line, employee, period);
    }

    @Transactional
    public PayrollLine recalculateLine(Long companyId, PayrollLine line, Employee employee, PayrollPeriod period) {
        int year = period.getPeriodYear();
        int month = period.getPeriodMonth();
        LocalDate at = YearMonth.of(year, month).atEndOfMonth();

        BigDecimal sgkCeiling = param(companyId, at, "HR_SGK_CEILING", "0");
        BigDecimal sgkEmployeeRate = param(companyId, at, "HR_SGK_EMPLOYEE_RATE", "14");
        BigDecimal unempEmployeeRate = param(companyId, at, "HR_UNEMPLOYMENT_EMPLOYEE_RATE", "1");
        BigDecimal sgkEmployerRate = param(companyId, at, "HR_SGK_EMPLOYER_RATE", "20.75");
        BigDecimal unempEmployerRate = param(companyId, at, "HR_UNEMPLOYMENT_EMPLOYER_RATE", "2");
        BigDecimal stampTaxRate = param(companyId, at, "HR_STAMP_TAX_RATE", "0.759");
        BigDecimal minWageGross = param(companyId, at, "HR_MIN_WAGE_GROSS", "0");
        if (minWageGross.signum() <= 0 || sgkCeiling.signum() <= 0) {
            // Parametresiz dönemde sessizce 0 alınıp yanlış bordro üretilmesin.
            throw new BusinessRuleViolationException(year + " yılı için Asgari Ücret ve SGK Tavanı tanımlı değil: İnsan Kaynakları > Yıl-Bazlı Bordro Parametreleri ekranından girin.");
        }
        BigDecimal besRate = "DAHIL".equalsIgnoreCase(employee.getBesStatus())
                ? param(companyId, at, "HR_BES_RATE", "3") : BigDecimal.ZERO;
        String brackets = paramStr(companyId, at, "HR_INCOME_TAX_BRACKETS", "");

        // bkz. PROGRESS madde 135 BÖLÜM D ([TC-BORDRO-012/013]) - yemek/yol yardımı istisna
        // sınırları (yıl-bazlı). İstisna aşan kısım brüt'e (GV/SGK matrahına) eklenir.
        BigDecimal mealExemptDaily = param(companyId, at, "HR_MEAL_EXEMPT_DAILY", "0");
        BigDecimal transportExemptDaily = param(companyId, at, "HR_TRANSPORT_EXEMPT_DAILY", "0");
        // 30 gün üzerinden fiilen çalışılan gün (eksik gün düşülür).
        BigDecimal workedDayCount = new BigDecimal("30").subtract(nz(line.getMissingDays())).max(BigDecimal.ZERO);
        line.setWorkedDays(workedDayCount);
        BigDecimal mealGross = nz(employee.getMealAllowanceDaily()).multiply(workedDayCount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal mealExempt = nz(employee.getMealAllowanceDaily()).min(mealExemptDaily)
                .multiply(workedDayCount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal mealTaxable = mealGross.subtract(mealExempt).max(BigDecimal.ZERO);
        BigDecimal transportGross = nz(employee.getTransportAllowanceDaily()).multiply(workedDayCount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal transportExempt = nz(employee.getTransportAllowanceDaily()).min(transportExemptDaily)
                .multiply(workedDayCount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal transportTaxable = transportGross.subtract(transportExempt).max(BigDecimal.ZERO);
        line.setMealAllowance(mealGross);
        line.setTransportAllowance(transportGross);

        // bkz. PROGRESS madde 237 FAZ 3 - Genelleştirilmiş Kazanç/Kesinti Kalemi sistemi: bu
        // satıra eklenmiş ad-hoc kalemler (varsa) - Yemek/Yol'un aksine personel kartına değil
        // DOĞRUDAN bu satıra bağlıdır (bkz. PayrollLineItem). Yeni satır henüz kaydedilmediyse
        // (id=null, generatePeriod ilk oluşturma anındaki gibi) hiç kalem olamaz.
        BigDecimal itemsTaxable = BigDecimal.ZERO;
        BigDecimal itemsExempt = BigDecimal.ZERO;
        BigDecimal itemsDeduction = BigDecimal.ZERO;
        if (line.getId() != null) {
            for (PayrollLineItem li : payrollLineItemRepository.findByPayrollLineId(line.getId())) {
                PayrollItemDefinition def = payrollItemDefinitionRepository.findById(li.getItemDefinitionId()).orElse(null);
                if (def == null) {
                    continue;
                }
                BigDecimal amount = nz(li.getAmount());
                if (def.getItemType() == PayrollItemType.DEDUCTION) {
                    li.setTaxableAmount(BigDecimal.ZERO);
                    li.setExemptAmount(BigDecimal.ZERO);
                    itemsDeduction = itemsDeduction.add(amount);
                } else {
                    BigDecimal taxable;
                    BigDecimal exempt;
                    switch (def.getTaxTreatment()) {
                        case FULLY_EXEMPT -> {
                            exempt = amount;
                            taxable = BigDecimal.ZERO;
                        }
                        case EXEMPT_WITH_DAILY_CAP -> {
                            String capKey = def.getExemptDailyCapParamKey();
                            BigDecimal cap = (capKey == null || capKey.isBlank()) ? BigDecimal.ZERO : param(companyId, at, capKey, "0");
                            BigDecimal capTotal = cap.multiply(workedDayCount).setScale(2, RoundingMode.HALF_UP);
                            exempt = amount.min(capTotal).max(BigDecimal.ZERO);
                            taxable = amount.subtract(exempt).max(BigDecimal.ZERO);
                        }
                        default -> {
                            taxable = amount;
                            exempt = BigDecimal.ZERO;
                        }
                    }
                    li.setTaxableAmount(taxable);
                    li.setExemptAmount(exempt);
                    itemsTaxable = itemsTaxable.add(taxable);
                    itemsExempt = itemsExempt.add(exempt);
                }
                payrollLineItemRepository.save(li);
            }
        }

        BigDecimal disability = BigDecimal.ZERO;
        int degree = employee.getDisabilityDegree() == null ? 0 : employee.getDisabilityDegree();
        if (degree >= 1 && degree <= 3) {
            disability = param(companyId, at, "HR_DISABILITY_DEDUCTION_" + degree, "0");
        }

        // Kümülatif GV matrahı - aynı yıl önceki dönemler.
        List<PayrollLine> prior = payrollLineRepository.findPriorLinesInYear(employee.getId(), year, month);
        BigDecimal cumBaseBefore = prior.stream().map(PayrollLine::getIncomeTaxBase)
                .filter(v -> v != null).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cumMwBaseBefore = minWageCumulativeBaseBefore(companyId, employee.getId(), year, month);

        // Fazla mesai (%50 / %100) - saatlik ücret = aylık brüt / aylık normal çalışma saati.
        // bkz. test.md HC-14 - varsayılan 225 (30 gün × 7,5 saat / haftalık 45 saat); sözleşmesel
        // farklı çalışma süresi olan işletme HR_MONTHLY_WORK_HOURS ile değiştirebilir.
        BigDecimal monthlyWorkHours = param(companyId, at, "HR_MONTHLY_WORK_HOURS", "225");
        if (monthlyWorkHours.signum() <= 0) {
            monthlyWorkHours = new BigDecimal("225");
        }
        BigDecimal fullMonthGross = "GROSS".equalsIgnoreCase(employee.getSalaryType())
                ? nz(employee.getGrossSalary()) : BigDecimal.ZERO; // NET ise gross-up ile bulunur
        BigDecimal fullMonthNet = nz(employee.getBaseNetSalary());
        // test.md IK-02 - eksik gün (ücretsiz izin/rapor/devamsızlık): ücret, SGK tavanı ve asgari ücret istisnası
        // ÇALIŞILAN GÜN oranında hesaplanır (5510 s.K. prim günü, GVK). NET sözleşmede anlaşılan net gün oranında
        // ödenir ve ondan brüte çıkılır. Eskiden SGK/GV tam ay üzerinden kesilip eksik gün tutarı ayrıca net'ten
        // düşülüyordu (mükerrer kesinti + SGK'ya fazla matrah). Eksik gün yoksa oran 1 - sonuç değişmez.
        BigDecimal dayRatio = workedDayCount.divide(new BigDecimal("30"), 6, RoundingMode.HALF_UP);
        // Önce çarp sonra böl (oranı yuvarlayıp çarpmak 28/30 gibi oranlarda kuruş sapması üretir).
        BigDecimal effectiveSgkCeiling = prorate(sgkCeiling, workedDayCount);
        BigDecimal baseGross = prorate(fullMonthGross, workedDayCount);
        BigDecimal targetNet = prorate(fullMonthNet, workedDayCount);
        // Bilgi amaçlı: eksik günün ücrete etkisi (brüt sözleşmede brüt, net sözleşmede net) - net'ten AYRICA düşülmez.
        line.setMissingDayDeduction("GROSS".equalsIgnoreCase(employee.getSalaryType())
                ? fullMonthGross.subtract(baseGross) : fullMonthNet.subtract(targetNet));
        BigDecimal refMonthlyGross = fullMonthGross.signum() > 0 ? fullMonthGross
                : fullMonthNet.multiply(new BigDecimal("1.55")); // gross-up öncesi kaba tahmin (yalnızca mesai saatlik ücreti için)
        BigDecimal hourly = refMonthlyGross.divide(monthlyWorkHours, 4, RoundingMode.HALF_UP);
        BigDecimal ot50 = hourly.multiply(nz(line.getOvertime50Hours())).multiply(param(companyId, at, "HR_OVERTIME_RATE_50", "1.5"));
        BigDecimal ot100 = hourly.multiply(nz(line.getOvertime100Hours())).multiply(param(companyId, at, "HR_OVERTIME_RATE_100", "2.0"));
        BigDecimal overtimeAmount = ot50.add(ot100).setScale(2, RoundingMode.HALF_UP);
        line.setOvertimeAmount(overtimeAmount);

        // Prim/ikramiye ([TC-BORDRO-013]) + yardımların istisna aşan (vergiye tabi) kısmı brüt'e
        // katılır + genelleştirilmiş kalemlerin vergiye tabi kısmı (bkz. yukarısı).
        BigDecimal bonus = nz(line.getOvertimeBonus()).add(nz(line.getBonus()))
                .add(mealTaxable).add(transportTaxable).add(itemsTaxable);

        LegalPayrollEngine.Params p = new LegalPayrollEngine.Params(
                effectiveSgkCeiling,
                sgkEmployeeRate, unempEmployeeRate, sgkEmployerRate, unempEmployerRate,
                stampTaxRate, brackets, prorate(minWageGross, workedDayCount),
                cumBaseBefore, cumMwBaseBefore, disability, besRate, dayRatio);

        LegalPayrollEngine.Breakdown b = "GROSS".equalsIgnoreCase(employee.getSalaryType())
                ? LegalPayrollEngine.computeFromGross(baseGross, overtimeAmount, bonus, p)
                : LegalPayrollEngine.grossUp(targetNet, overtimeAmount, bonus, p);

        BigDecimal besDeduction = pct(minWithCeiling(b.gross(), effectiveSgkCeiling), besRate);
        line.setGrossSalary(b.gross());
        line.setSgkEmployee(b.sgkEmployee());
        line.setUnemploymentEmployee(b.unemploymentEmployee());
        line.setUnemploymentEmployer(b.unemploymentEmployer());
        line.setSgkEmployerShare(b.sgkEmployer());
        line.setIncomeTaxBase(b.incomeTaxBase());
        line.setIncomeTaxBaseCumulative(b.cumulativeBaseAfter());
        line.setIncomeTax(b.incomeTax());
        line.setStampTax(b.stampTax());
        line.setMinwageIncomeTaxExemption(b.minWageIncomeTaxExemption());
        line.setMinwageStampTaxExemption(b.minWageStampTaxExemption());
        line.setDisabilityDeduction(b.disabilityDeduction());
        line.setBesDeduction(besDeduction);

        BigDecimal incomeTaxNet = b.incomeTax().subtract(b.minWageIncomeTaxExemption()).max(BigDecimal.ZERO);
        BigDecimal stampTaxNet = b.stampTax().subtract(b.minWageStampTaxExemption()).max(BigDecimal.ZERO);
        // bkz. PROGRESS madde 133 FAZ B ([TC-BORDRO-008]) - İİK 83: net maaşın 1/4 sınırı;
        // NAFAKA istisna + öncelikli. Aktif icra dosyalarından hesaplanır (dosya bakiyeleri
        // postToFinance'te düşülür - recalc idempotent kalsın diye).
        BigDecimal netForGarnishment = b.gross()
                .subtract(b.sgkEmployee()).subtract(b.unemploymentEmployee())
                .subtract(incomeTaxNet).subtract(stampTaxNet).subtract(besDeduction).max(BigDecimal.ZERO);
        BigDecimal garnishment = computeGarnishment(companyId, employee.getId(), netForGarnishment);
        line.setGarnishmentDeduction(garnishment);
        BigDecimal privateIns = nz(line.getPrivateInsuranceDeduction());

        // bkz. PROGRESS madde 135 BÖLÜM D ([TC-BORDRO-014]) - SGK teşviki: 5510/81-ı 5 puanlık
        // indirim (ve 6111/7103 ilave istihdam) işveren SGK payından düşülür. Teşvik kodu
        // personel kartında; oran yıl-bazlı parametre (HR_SGK_INCENTIVE_<kod>_RATE, yoksa
        // HR_SGK_INCENTIVE_DEFAULT_RATE).
        BigDecimal sgkIncentive = BigDecimal.ZERO;
        String incentiveCode = employee.getSgkIncentiveCode();
        if (incentiveCode != null && !incentiveCode.isBlank()) {
            BigDecimal incentiveRate = param(companyId, at, "HR_SGK_INCENTIVE_" + incentiveCode.trim() + "_RATE",
                    paramStr(companyId, at, "HR_SGK_INCENTIVE_DEFAULT_RATE", "5"));
            BigDecimal sgkBaseForIncentive = minWithCeiling(b.gross(), effectiveSgkCeiling);
            sgkIncentive = pct(sgkBaseForIncentive, incentiveRate)
                    .min(b.sgkEmployer().add(b.unemploymentEmployer()));
        }
        line.setSgkIncentiveAmount(sgkIncentive);

        // 361 kovası: tüm SGK payı (işçi + işsizlik işçi + işveren + işsizlik işveren) − teşvik.
        BigDecimal sgkBucket = b.sgkEmployee().add(b.unemploymentEmployee())
                .add(b.sgkEmployer()).add(b.unemploymentEmployer())
                .subtract(sgkIncentive).max(BigDecimal.ZERO);
        // 360 kovası: gelir + damga (istisna düşülmüş) + BES + icra + özel sigorta.
        BigDecimal taxBucket = incomeTaxNet.add(stampTaxNet).add(besDeduction).add(garnishment).add(privateIns);
        line.setSgkEmployer(sgkBucket);
        line.setTaxWithholding(taxBucket);

        BigDecimal netPayable = b.gross()
                .subtract(b.sgkEmployee()).subtract(b.unemploymentEmployee())
                .subtract(incomeTaxNet).subtract(stampTaxNet)
                .subtract(besDeduction).subtract(garnishment).subtract(privateIns)
                .subtract(nz(line.getAdvanceDeduction()))
                // bkz. PROGRESS madde 237 FAZ 3 - genelleştirilmiş DEDUCTION kalemleri Avans İLE
                // AYNI muameleyi görür: net'ten düşer ama işveren maliyetinin (taxBucket) DIŞINDA
                // kalır (zaten ödenmiş/borç sayılmayan bir kesinti varsayılır).
                .subtract(itemsDeduction)
                // istisna kapsamındaki (vergisiz) yardımlar net'e eklenir
                .add(mealExempt).add(transportExempt).add(itemsExempt)
                .setScale(2, RoundingMode.HALF_UP);
        line.setNetPayable(netPayable);
        line.setNetSalary(netPayable); // legacy alan - EFT/rapor uyumluluğu

        BigDecimal employerCost = netPayable.add(sgkBucket).add(taxBucket).setScale(2, RoundingMode.HALF_UP);
        line.setEmployerCost(employerCost);
        return line;
    }

    @Transactional
    public PayrollLine updateLine(Long companyId, Long lineId, java.util.Map<String, BigDecimal> fields, String missingDayReasonCode) {
        PayrollLine line = payrollLineRepository.findById(lineId).orElseThrow(() -> new IllegalArgumentException("Bordro satiri bulunamadı: id=" + lineId));
        applyIfPresent(fields, "overtimeBonus", line::setOvertimeBonus);
        applyIfPresent(fields, "bonus", line::setBonus);
        applyIfPresent(fields, "advanceDeduction", line::setAdvanceDeduction);
        applyIfPresent(fields, "garnishmentDeduction", line::setGarnishmentDeduction);
        applyIfPresent(fields, "privateInsuranceDeduction", line::setPrivateInsuranceDeduction);
        applyIfPresent(fields, "overtime50Hours", line::setOvertime50Hours);
        applyIfPresent(fields, "overtime100Hours", line::setOvertime100Hours);
        applyIfPresent(fields, "missingDays", line::setMissingDays);
        if (missingDayReasonCode != null) {
            line.setMissingDayReasonCode(missingDayReasonCode.isBlank() ? null : missingDayReasonCode);
        }
        recalculateLine(companyId, line);
        return payrollLineRepository.save(line);
    }

    /** bkz. PROGRESS madde 237 FAZ 3 - satır-detay modalındaki "Kalem Ekle". */
    @Transactional
    public PayrollLine addLineItem(Long companyId, Long lineId, Long itemDefinitionId, BigDecimal amount, String note) {
        PayrollLine line = payrollLineRepository.findById(lineId)
                .orElseThrow(() -> new IllegalArgumentException("Bordro satırı bulunamadı: id=" + lineId));
        PayrollItemDefinition def = payrollItemDefinitionRepository.findByIdAndCompanyId(itemDefinitionId, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Bordro kalemi tanımı bulunamadı: id=" + itemDefinitionId));
        if (Boolean.FALSE.equals(def.getIsActive())) {
            throw new BusinessRuleViolationException("Bu kalem tanımı pasif - yeni satıra eklenemez");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Tutar sıfırdan büyük olmalıdır");
        }
        PayrollLineItem item = new PayrollLineItem();
        item.setPayrollLineId(lineId);
        item.setItemDefinitionId(itemDefinitionId);
        item.setAmount(amount);
        item.setNote(note);
        payrollLineItemRepository.save(item);
        recalculateLine(companyId, line);
        return payrollLineRepository.save(line);
    }

    /** bkz. #addLineItem - satırdan bir kalemi kaldırır ve satırı yeniden hesaplar. */
    @Transactional
    public PayrollLine removeLineItem(Long companyId, Long lineItemId) {
        PayrollLineItem item = payrollLineItemRepository.findById(lineItemId)
                .orElseThrow(() -> new IllegalArgumentException("Bordro kalemi bulunamadı: id=" + lineItemId));
        Long lineId = item.getPayrollLineId();
        payrollLineItemRepository.delete(item);
        PayrollLine line = payrollLineRepository.findById(lineId)
                .orElseThrow(() -> new IllegalArgumentException("Bordro satırı bulunamadı: id=" + lineId));
        recalculateLine(companyId, line);
        return payrollLineRepository.save(line);
    }

    private static void applyIfPresent(java.util.Map<String, BigDecimal> fields, String key, java.util.function.Consumer<BigDecimal> setter) {
        if (fields != null && fields.containsKey(key) && fields.get(key) != null) {
            setter.accept(fields.get(key));
        }
    }

    /** Yıl-bazlı parametre (yoksa SystemParameterService, o da yoksa {@code dflt}). */
    private BigDecimal param(Long companyId, LocalDate at, String key, String dflt) {
        return PayrollTaxCalculator.safeDecimal(paramStr(companyId, at, key, dflt),
                PayrollTaxCalculator.safeDecimal(dflt, BigDecimal.ZERO));
    }

    /**
     * bkz. test.md FP-01 FAZ 3 - eski {@code payroll_parameter_versions} birleştirildi:
     * {@code parameter_value} COMPANY tarih-dilimi → {@code system_parameters} → kod varsayılanı.
     * (Davranış korunur: taşınan satırlar bire bir aynı; katalog-varsayılan katmanı devreye girmez.)
     */
    private String paramStr(Long companyId, LocalDate at, String key, String dflt) {
        return parameterResolver.resolveScopedOnly(companyId, key, ScopeContext.company(), at)
                .orElseGet(() -> systemParameterService.getString(companyId, key, dflt));
    }

    /** bkz. PROGRESS madde 133 FAZ B ([TC-BORDRO-008]) - İİK 83: NAFAKA sınırsız + öncelikli;
     * DİGER dosyalar toplamda net maaşın 1/4'üyle sınırlı. Dosya bakiyeleri burada DÜŞÜLMEZ
     * (recalc idempotent) - {@link #postToFinance}'te düşülür. */
    private BigDecimal computeGarnishment(Long companyId, Long employeeId, BigDecimal net) {
        java.util.List<com.serp.domain.hr.EmployeeGarnishment> files = employeeGarnishmentRepository
                .findByCompanyIdAndEmployeeIdAndStatusOrderByPriorityAscIdAsc(companyId, employeeId, "ACTIVE");
        if (files.isEmpty() || net.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal nafaka = BigDecimal.ZERO;
        BigDecimal diger = BigDecimal.ZERO;
        for (var f : files) {
            BigDecimal due = nz(f.getMonthlyAmount()).min(nz(f.getRemainingAmount()).signum() > 0 ? nz(f.getRemainingAmount()) : nz(f.getMonthlyAmount()));
            if ("NAFAKA".equalsIgnoreCase(f.getType())) {
                nafaka = nafaka.add(due);
            } else {
                diger = diger.add(due);
            }
        }
        BigDecimal quarterLimit = net.divide(BigDecimal.valueOf(4), 2, RoundingMode.HALF_UP);
        BigDecimal digerCapped = diger.min(quarterLimit);
        return nafaka.add(digerCapped).min(net).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal minWithCeiling(BigDecimal v, BigDecimal ceiling) {
        return (ceiling != null && ceiling.signum() > 0) ? v.min(ceiling) : v;
    }

    /** Dosyaya {@code available} tutar kadar kesinti uygular, dosya bakiyesini düşürür,
     * biterse CLOSED yapar; kalan (uygulanamayan) tutarı döndürür. */
    private BigDecimal applyGarnishmentToFile(com.serp.domain.hr.EmployeeGarnishment f, BigDecimal available) {
        BigDecimal remaining = nz(f.getRemainingAmount());
        BigDecimal cap = remaining.signum() > 0 ? remaining.min(nz(f.getMonthlyAmount())) : nz(f.getMonthlyAmount());
        BigDecimal take = available.min(cap.signum() > 0 ? cap : available);
        if (take.signum() <= 0) {
            return available;
        }
        if (remaining.signum() > 0) {
            BigDecimal left = remaining.subtract(take).max(BigDecimal.ZERO);
            f.setRemainingAmount(left);
            if (left.signum() == 0) {
                f.setStatus("CLOSED");
            }
            employeeGarnishmentRepository.save(f);
        }
        return available.subtract(take);
    }

    private static BigDecimal pct(BigDecimal amount, BigDecimal rate) {
        return nz(amount).multiply(nz(rate)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    /** Bordronun kullandığı gelir vergisi dilimleri (yıl bazlı parametre → sistem parametresi) - tazminat da AYNISINI
     * kullanır ki kümülatif vergileme bordroyla tutarlı olsun. */
    public String incomeTaxBrackets(Long companyId, LocalDate at) {
        return paramStr(companyId, at, "HR_INCOME_TAX_BRACKETS", "");
    }

    /** Aynı yıl içinde {@code monthExclusive}'ten ÖNCEKİ dönem bordrolarının kümülatif gelir vergisi matrahı. */
    /** test.md IK-06 - bordro ile AYNI kaynaktan SGK oranları/tavanı (tazminattaki izin ücreti SGK'sı için). */
    public record SgkRates(BigDecimal ceiling, BigDecimal employee, BigDecimal unemploymentEmployee, BigDecimal employer,
            BigDecimal unemploymentEmployer) {}

    /** Bordroyla aynı tarihli kaynaktan brüt asgari ücret. */
    public BigDecimal minWageGross(Long companyId, LocalDate at) {
        return param(companyId, at, "HR_MIN_WAGE_GROSS", "0");
    }

    public SgkRates sgkRates(Long companyId, LocalDate at) {
        return new SgkRates(param(companyId, at, "HR_SGK_CEILING", "0"),
                param(companyId, at, "HR_SGK_EMPLOYEE_RATE", "14"),
                param(companyId, at, "HR_UNEMPLOYMENT_EMPLOYEE_RATE", "1"),
                param(companyId, at, "HR_SGK_EMPLOYER_RATE", "20.75"),
                param(companyId, at, "HR_UNEMPLOYMENT_EMPLOYER_RATE", "2"));
    }

    /** test.md IK-06 - personelin o aydaki bordrolarında SGK primine esas tutulan kazanç (işçi SGK payından geri
     * hesaplanır); izin ücretine o ay için kalan SGK tavanını bulmakta kullanılır. */
    public BigDecimal sgkBaseInMonth(Long companyId, Long employeeId, int year, int month) {
        BigDecimal rate = sgkRates(companyId, LocalDate.of(year, month, 1).plusMonths(1).minusDays(1)).employee();
        if (rate.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return payrollLineRepository.findLinesInMonth(employeeId, year, month).stream()
                .map(PayrollLine::getSgkEmployee).filter(v -> v != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .multiply(new BigDecimal("100")).divide(rate, 2, RoundingMode.HALF_UP);
    }

    public BigDecimal cumulativeIncomeTaxBase(Long employeeId, int year, int monthExclusive) {
        return payrollLineRepository.findPriorLinesInYear(employeeId, year, monthExclusive).stream()
                .map(PayrollLine::getIncomeTaxBase).filter(v -> v != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Asgari ücret GV istisnasının yıl içi kümülatif matrahı ({@code month} öncesi). test.md IK-04 - eskiden "(ay sırası
     * − 1) × BUGÜNKÜ asgari ücret matrahı" yaklaşımı kullanılıyordu: yıl içinde işe girende çalışmadığı ayların
     * istisnası da sayılıyor (istisna fazla), yıl içinde asgari ücret değiştiyse geçmiş aylar yeni tutarla
     * hesaplanıyordu. Artık yalnızca personelin O YIL fiilen bordrosu olan her ay için, O AYIN asgari ücret/SGK
     * parametreleriyle ve o ayın çalışılan günü oranında (IK-02 ile tutarlı) toplanır.
     */
    private BigDecimal minWageCumulativeBaseBefore(Long companyId, Long employeeId, int year, int month) {
        BigDecimal total = BigDecimal.ZERO;
        for (Object[] row : payrollLineRepository.findPriorLineMonthsInYear(employeeId, year, month)) {
            int m = ((Number) row[0]).intValue();
            BigDecimal worked = row[1] == null ? new BigDecimal("30") : (BigDecimal) row[1];
            LocalDate at = YearMonth.of(year, m).atEndOfMonth();
            BigDecimal minWageGross = prorate(param(companyId, at, "HR_MIN_WAGE_GROSS", "0"), worked);
            if (minWageGross.signum() <= 0) {
                continue;
            }
            BigDecimal sgkEmployeeRate = param(companyId, at, "HR_SGK_EMPLOYEE_RATE", "14");
            BigDecimal unempEmployeeRate = param(companyId, at, "HR_UNEMPLOYMENT_EMPLOYEE_RATE", "1");
            total = total.add(minWageGross.subtract(pct(minWageGross, sgkEmployeeRate))
                    .subtract(pct(minWageGross, unempEmployeeRate)).max(BigDecimal.ZERO));
        }
        return total;
    }

    /**
     * test.md IK-01 - NET sözleşmeli personelin tam aylık (eksik gün, mesai, prim, yardım YOK) BRÜT karşılığı: bordro ile
     * AYNI parametreler ve AYNI kümülatif GV matrahı (o ay öncesi bordrolar) ile net'ten brüte çıkılır. Kıdem/ihbar
     * tazminatı tabanı içindir - eskiden net maaş doğrudan brüt gibi kullanılıyordu (~%20 eksik tazminat).
     */
    public BigDecimal grossEquivalentOfNet(Long companyId, Employee employee, LocalDate at) {
        int year = at.getYear();
        int month = at.getMonthValue();
        LocalDate end = YearMonth.of(year, month).atEndOfMonth();
        BigDecimal disability = BigDecimal.ZERO;
        int degree = employee.getDisabilityDegree() == null ? 0 : employee.getDisabilityDegree();
        if (degree >= 1 && degree <= 3) {
            disability = param(companyId, end, "HR_DISABILITY_DEDUCTION_" + degree, "0");
        }
        LegalPayrollEngine.Params p = new LegalPayrollEngine.Params(
                param(companyId, end, "HR_SGK_CEILING", "0"),
                param(companyId, end, "HR_SGK_EMPLOYEE_RATE", "14"),
                param(companyId, end, "HR_UNEMPLOYMENT_EMPLOYEE_RATE", "1"),
                param(companyId, end, "HR_SGK_EMPLOYER_RATE", "20.75"),
                param(companyId, end, "HR_UNEMPLOYMENT_EMPLOYER_RATE", "2"),
                param(companyId, end, "HR_STAMP_TAX_RATE", "0.759"),
                paramStr(companyId, end, "HR_INCOME_TAX_BRACKETS", ""),
                param(companyId, end, "HR_MIN_WAGE_GROSS", "0"),
                cumulativeIncomeTaxBase(employee.getId(), year, month),
                minWageCumulativeBaseBefore(companyId, employee.getId(), year, month),
                disability, BigDecimal.ZERO, BigDecimal.ONE);
        return LegalPayrollEngine.grossUp(nz(employee.getBaseNetSalary()), BigDecimal.ZERO, BigDecimal.ZERO, p).gross();
    }

    /** Aylık tutarın çalışılan güne düşen kısmı (30 gün esası). */
    private static BigDecimal prorate(BigDecimal monthly, BigDecimal workedDays) {
        return nz(monthly).multiply(workedDays).divide(new BigDecimal("30"), 2, RoundingMode.HALF_UP);
    }

    /** Dönemle kesişen onaylı ücretsiz izin / rapor günleri (HR_UNPAID_LEAVE_TYPES). */
    private BigDecimal missingDaysFromLeaves(Employee employee, LocalDate periodStart, LocalDate periodEnd) {
        List<LeaveRequest> overlapping = leaveRequestRepository.findOverlapping(employee.getId(), LeaveStatus.ONAYLANDI, periodStart, periodEnd);
        java.util.Set<String> unpaidTypes = java.util.Arrays.stream(
                        systemParameterService.getString(employee.getCompanyId(), "HR_UNPAID_LEAVE_TYPES",
                                "UCRETSIZ,HASTALIK_RAPORU").split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(java.util.stream.Collectors.toSet());
        return overlapping.stream()
                .filter(lr -> lr.getLeaveType() != null && unpaidTypes.contains(lr.getLeaveType()))
                .map(lr -> clampToPeriod(lr, periodStart, periodEnd))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .min(new BigDecimal("30"));
    }

    private BigDecimal clampToPeriod(LeaveRequest lr, LocalDate periodStart, LocalDate periodEnd) {
        LocalDate effectiveStart = lr.getStartDate().isBefore(periodStart) ? periodStart : lr.getStartDate();
        LocalDate effectiveEnd = lr.getEndDate().isAfter(periodEnd) ? periodEnd : lr.getEndDate();
        if (effectiveEnd.isBefore(effectiveStart)) {
            return BigDecimal.ZERO;
        }
        return leaveCalendarService.netWorkingDays(lr.getCompanyId(), effectiveStart, effectiveEnd);
    }

    @Transactional
    public PayrollPeriod postToFinance(Long companyId, Long periodId, Long actingUserId) {
        PayrollPeriod period = payrollPeriodRepository.findById(periodId).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElseThrow(() -> new IllegalArgumentException("Bordro dönemi bulunamadı: id=" + periodId));
        if (!companyId.equals(period.getCompanyId())) {
            throw new IllegalArgumentException("Bordro dönemi bulunamadı: id=" + periodId);
        }
        if (period.getStatus() == PayrollPeriodStatus.POSTED_TO_FINANCE) {
            throw new BusinessRuleViolationException("Bu dönem zaten Finansa tahakkuk ettirilmiş (mükerrer kayıt engellendi)");
        }
        List<PayrollLine> lines = payrollLineRepository.findByPayrollPeriodId(periodId);
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("Bu dönemde bordro satırı yok - önce dönemi oluşturun");
        }

        // bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı": şirkette HİÇ aktif eşleştirme
        // yoksa (varsayılan, opt-in), bugünkü (bu proje ÖNCESİ) toplu-postalama yoluna AYNEN
        // düşülür - sıfır regresyon garantisi. En az bir eşleştirme varsa kişi/departman bazlı
        // çözüp AYNI hesaba düşenleri birleştiren motor (bkz. PayrollJournalBuilder) devreye girer.
        JournalEntry saved = payrollAccountMappingResolverService.hasAnyMapping(companyId)
                ? postViaPayrollAccountMappings(companyId, period, lines, actingUserId)
                : postViaBulkRule(companyId, period, lines, actingUserId);

        // bkz. PROGRESS madde 133 FAZ B ([TC-BORDRO-008]) - icra dosya bakiyeleri tahakkukta
        // düşülür (NAFAKA önce), bakiye biten dosya CLOSED.
        for (PayrollLine line : lines) {
            BigDecimal cut = nz(line.getGarnishmentDeduction());
            if (cut.signum() <= 0) {
                continue;
            }
            for (var f : employeeGarnishmentRepository.findByCompanyIdAndEmployeeIdAndStatusOrderByPriorityAscIdAsc(
                    companyId, line.getEmployeeId(), "ACTIVE")) {
                if (cut.signum() <= 0) {
                    break;
                }
                if (!"NAFAKA".equalsIgnoreCase(f.getType())) {
                    continue;
                }
                cut = applyGarnishmentToFile(f, cut);
            }
            for (var f : employeeGarnishmentRepository.findByCompanyIdAndEmployeeIdAndStatusOrderByPriorityAscIdAsc(
                    companyId, line.getEmployeeId(), "ACTIVE")) {
                if (cut.signum() <= 0) {
                    break;
                }
                if ("NAFAKA".equalsIgnoreCase(f.getType())) {
                    continue;
                }
                cut = applyGarnishmentToFile(f, cut);
            }
        }

        period.setStatus(PayrollPeriodStatus.POSTED_TO_FINANCE);
        period.setPostedJournalEntryId(saved.getId());
        period.setPostedAt(LocalDateTime.now());
        return payrollPeriodRepository.save(period);
    }

    /** bkz. #postToFinance sınıf yorumu - eşleştirme yokken (varsayılan) bugünkü (bu proje
     * ÖNCESİ) toplu 4-satırlık posting_rule_lines/PostingRuleEngine yolunun AYNEN korunmuş hali. */
    private JournalEntry postViaBulkRule(Long companyId, PayrollPeriod period, List<PayrollLine> lines, Long actingUserId) {
        BigDecimal totalNetPayable = lines.stream().map(PayrollLine::getNetPayable).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalSgk = lines.stream().map(PayrollLine::getSgkEmployer).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalTax = lines.stream().map(PayrollLine::getTaxWithholding).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalEmployerCost = lines.stream().map(PayrollLine::getEmployerCost).reduce(BigDecimal.ZERO, BigDecimal::add);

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
        return journalPostingService.post(context);
    }

    /** bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" - {@link PayrollJournalBuilder}'ın
     * ürettiği (hesaba göre birleştirilmiş) satırlardan doğrudan bir {@link JournalEntry} inşa
     * eder. {@code PostingRuleEngine}/{@code posting_rule_lines} BİLİNÇLİ olarak BYPASS edilir
     * (o motor "sabit N satır" varsayımıyla tasarlanmış, kişi bazlı DEĞİŞKEN satır sayısını
     * desteklemez) - ama numara üretimi/fiş tipi tespiti/kilitli dönem kontrolü İÇİN AYNI paylaşılan
     * servisler ({@link ResilientJournalNumberService}/{@link JournalVoucherTypeResolver}/
     * {@link AccountingPeriodLockService}) kullanılır, {@link JournalPostingService}'in KENDİSİ
     * hiç değiştirilmez (diğer TÜM modüllerin ona olan bağımlılığı sıfır risk altında kalır). */
    private JournalEntry postViaPayrollAccountMappings(Long companyId, PayrollPeriod period, List<PayrollLine> lines, Long actingUserId) {
        accountingPeriodLockService.assertNotLocked(companyId, YearMonth.of(period.getPeriodYear(), period.getPeriodMonth()).atEndOfMonth());

        java.util.Map<Long, Employee> employeesById = employeeRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(Employee::getId, e -> e));
        List<Long> lineIds = lines.stream().map(PayrollLine::getId).toList();
        List<PayrollLineItem> allItems = payrollLineItemRepository.findByPayrollLineIdIn(lineIds);
        java.util.Map<Long, List<PayrollLineItem>> itemsByLineId = allItems.stream()
                .collect(java.util.stream.Collectors.groupingBy(PayrollLineItem::getPayrollLineId));
        java.util.Map<Long, PayrollItemDefinition> itemDefinitionsById = payrollItemDefinitionRepository
                .findByCompanyIdOrderBySortOrderAscIdAsc(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(PayrollItemDefinition::getId, d -> d));

        List<PayrollJournalBuilder.BuiltLine> builtLines = payrollJournalBuilder.build(
                companyId, lines, employeesById, itemsByLineId, itemDefinitionsById);

        JournalEntry journalEntry = new JournalEntry();
        journalEntry.setCompanyId(companyId);
        journalEntry.setEntryNumber(resilientJournalNumberService.next(companyId));
        journalEntry.setEntryDate(YearMonth.of(period.getPeriodYear(), period.getPeriodMonth()).atEndOfMonth());
        journalEntry.setEntryType(JournalEntryType.OTOMATIK);
        journalEntry.setSourceEvent(PostingEventType.HR_PAYROLL_POSTED);
        journalEntry.setSourceDocumentId(period.getId());
        journalEntry.setDescription("Maaş Tahakkuk Fişi - Personel Hesap Bağlantısı (" + period.getPeriodYear() + "-"
                + String.format("%02d", period.getPeriodMonth()) + ")");
        journalEntry.setCreatedBy(actingUserId);
        journalEntry.setCreatedAt(LocalDateTime.now());
        journalEntry.setStatus(JournalStatus.POSTED);

        for (PayrollJournalBuilder.BuiltLine bl : builtLines) {
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(bl.accountCode());
            if (bl.side() == PostingSide.DEBIT) {
                line.setDebit(bl.amount());
            } else {
                line.setCredit(bl.amount());
            }
            journalEntry.addLine(line);
        }
        journalEntry.setVoucherType(journalVoucherTypeResolver.resolve(journalEntry.getLines()));
        return journalEntryRepository.save(journalEntry);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
