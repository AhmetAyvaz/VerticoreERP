package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollAccountRole;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    private final PayrollAccountMappingResolverService payrollAccountMappingResolverService;
    private final com.serp.repository.JournalEntryRepository journalEntryRepository;
    private final ResilientJournalNumberService resilientJournalNumberService;
    private final JournalVoucherTypeResolver journalVoucherTypeResolver;
    private final AccountingPeriodLockService accountingPeriodLockService;
    private final PayrollService payrollService;
    private final FinanceJournalPostingService financeJournalPostingService;
    private final AccountRoleService accountRoleService;

    public SeveranceService(
            SeveranceCalculationRepository severanceRepository,
            EmployeeRepository employeeRepository,
            ParameterResolver parameterResolver,
            JournalPostingService journalPostingService,
            PayrollAccountMappingResolverService payrollAccountMappingResolverService,
            com.serp.repository.JournalEntryRepository journalEntryRepository,
            ResilientJournalNumberService resilientJournalNumberService,
            JournalVoucherTypeResolver journalVoucherTypeResolver,
            AccountingPeriodLockService accountingPeriodLockService,
            PayrollService payrollService,
            FinanceJournalPostingService financeJournalPostingService,
            AccountRoleService accountRoleService) {
        this.financeJournalPostingService = financeJournalPostingService;
        this.accountRoleService = accountRoleService;
        this.severanceRepository = severanceRepository;
        this.employeeRepository = employeeRepository;
        this.parameterResolver = parameterResolver;
        this.journalPostingService = journalPostingService;
        this.payrollAccountMappingResolverService = payrollAccountMappingResolverService;
        this.journalEntryRepository = journalEntryRepository;
        this.resilientJournalNumberService = resilientJournalNumberService;
        this.journalVoucherTypeResolver = journalVoucherTypeResolver;
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.payrollService = payrollService;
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
                .orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + req.employeeId()));

        LocalDate hire = emp.getHireDate();
        LocalDate exit = req.exitDate() != null ? req.exitDate()
                : (emp.getTerminationDate() != null ? emp.getTerminationDate() : LocalDate.now());
        if (exit.isBefore(hire)) {
            throw new BusinessRuleViolationException("Çıkış tarihi işe giriş tarihinden önce olamaz");
        }
        Period svc = Period.between(hire, exit);
        long totalDays = ChronoUnit.DAYS.between(hire, exit);

        // test.md IK-01 - kıdem/ihbar tabanı GİYDİRİLMİŞ BRÜT ücrettir (Yargıtay): çıplak brüt + düzenli yardımlar.
        // Çıplak brüt: brüt sözleşmede sözleşme brütü; NET sözleşmede bordro motoruyla (aynı parametre + kümülatif
        // matrah) net'ten brüte çıkılır. Eskiden net maaş doğrudan brüt gibi kullanılıyordu (~%20 eksik tazminat).
        // Kullanıcı ekranda giydirilmiş brütü elle girdiyse o esas alınır.
        BigDecimal bareGross = "GROSS".equalsIgnoreCase(emp.getSalaryType()) && nz(emp.getGrossSalary()).signum() > 0
                ? emp.getGrossSalary()
                : nz(emp.getBaseNetSalary()).signum() > 0
                        ? payrollService.grossEquivalentOfNet(companyId, emp, exit)
                        : nz(emp.getGrossSalary());
        BigDecimal regularBenefits = nz(emp.getMealAllowanceDaily()).add(nz(emp.getTransportAllowanceDaily()))
                .multiply(BigDecimal.valueOf(30)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal monthlyGross = req.grossWageBase() != null && req.grossWageBase().signum() > 0
                ? req.grossWageBase()
                : bareGross.add(regularBenefits);
        BigDecimal ceiling = effectiveParam(companyId, "HR_SEVERANCE_CEILING", exit)
                .map(v -> PayrollTaxCalculator.safeDecimal(v, BigDecimal.ZERO))
                .orElse(BigDecimal.ZERO);
        BigDecimal cappedGross = (ceiling.signum() > 0) ? monthlyGross.min(ceiling) : monthlyGross;
        BigDecimal dailyWage = monthlyGross.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
        // Kullanılmayan yıllık izin ücreti ÇIPLAK ücretten ödenir (4857 m.59).
        BigDecimal bareDailyWage = bareGross.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
        // test.md IK-03 - ihbar/izin ücreti personelin O YILKI diğer ücretleriyle AYNI kümülatif dilimde vergilenir:
        // çıkış ayı dahil yıl içi bordroların GV matrahının ÜSTÜNE eklenir. Eskiden sıfırdan (%15) başlıyordu.
        BigDecimal cumulativeTaxBase = payrollService.cumulativeIncomeTaxBase(emp.getId(), exit.getYear(),
                exit.getMonthValue() + 1);

        // bkz. test.md HC-15 - gelir vergisi artan oranlı (HR_INCOME_TAX_BRACKETS), damga oranı
        // parametrik (HR_STAMP_TAX_RATE %). Kıdem tavanı gibi effective-date'li okunur.
        // Bordro ile AYNI kaynak (yıl bazlı parametre, yoksa sistem parametresi) - eskiden yalnızca yıl bazlı
        // parametre okunup yoksa düz %15'e düşülüyordu.
        String incomeTaxBrackets = payrollService.incomeTaxBrackets(companyId, exit);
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
        s.setBareGrossWage(bareGross);
        s.setRegularBenefitsMonthly(regularBenefits);
        s.setCumulativeTaxBaseBefore(cumulativeTaxBase);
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
        // Gelir vergisi ARTAN ORANLI ve kümülatif: vergi = f(kümülatif + kalem) - f(kümülatif); ihbar ve izin
        // kalemleri kümülatif matrahın üstüne sırayla yığılır.
        BigDecimal noticeGross = BigDecimal.ZERO;
        if (req.includeNotice()) {
            int weeks = noticeWeeks(totalDays);
            s.setNoticeWeeks(weeks);
            noticeGross = dailyWage.multiply(BigDecimal.valueOf(7L * weeks)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal incomeTax = incrementalTax(cumulativeTaxBase, noticeGross, incomeTaxBrackets);
            BigDecimal stamp = noticeGross.multiply(stampRate).setScale(2, RoundingMode.HALF_UP);
            s.setNoticeGross(noticeGross);
            s.setNoticeIncomeTax(incomeTax);
            s.setNoticeStampTax(stamp);
            s.setNoticeNet(noticeGross.subtract(incomeTax).subtract(stamp));
        }

        int leaveDays = req.unusedLeaveDays() == null ? 0 : Math.max(0, req.unusedLeaveDays());
        if (leaveDays > 0) {
            BigDecimal leaveGross = bareDailyWage.multiply(BigDecimal.valueOf(leaveDays)).setScale(2, RoundingMode.HALF_UP);
            // test.md IK-06 - izin ücreti SGK primine tabidir (5510 m.80): çıkış ayının kazancına eklenir, o ayın
            // bordrosunda kullanılmış SGK tavanı düşülür. GV matrahı = brüt − SGK/işsizlik işçi payı (bordroyla aynı).
            PayrollService.SgkRates rates = payrollService.sgkRates(companyId, exit);
            BigDecimal sgkBase = leaveGross;
            if (rates.ceiling().signum() > 0) {
                BigDecimal used = payrollService.sgkBaseInMonth(companyId, emp.getId(), exit.getYear(), exit.getMonthValue());
                sgkBase = leaveGross.min(rates.ceiling().subtract(used).max(BigDecimal.ZERO));
            }
            BigDecimal sgkEmployee = pct(sgkBase, rates.employee());
            BigDecimal unempEmployee = pct(sgkBase, rates.unemploymentEmployee());
            BigDecimal leaveTaxBase = leaveGross.subtract(sgkEmployee).subtract(unempEmployee);
            BigDecimal incomeTax = incrementalTax(cumulativeTaxBase.add(noticeGross), leaveTaxBase, incomeTaxBrackets);
            BigDecimal stamp = leaveGross.multiply(stampRate).setScale(2, RoundingMode.HALF_UP);
            s.setUnusedLeaveDays(leaveDays);
            s.setUnusedLeaveGross(leaveGross);
            s.setUnusedLeaveSgkEmployee(sgkEmployee);
            s.setUnusedLeaveUnemploymentEmployee(unempEmployee);
            s.setUnusedLeaveIncomeTax(incomeTax);
            s.setUnusedLeaveStampTax(stamp);
            s.setUnusedLeaveSgkEmployer(pct(sgkBase, rates.employer()));
            s.setUnusedLeaveUnemploymentEmployer(pct(sgkBase, rates.unemploymentEmployer()));
            s.setUnusedLeaveNet(leaveGross.subtract(sgkEmployee).subtract(unempEmployee).subtract(incomeTax).subtract(stamp));
        }

        s.setTotalNet(s.getSeveranceNet().add(s.getNoticeNet()).add(s.getUnusedLeaveNet()));
        s.setStatus("DRAFT");
        s.setCreatedAt(LocalDateTime.now());
        s.setCreatedBy(userId);
        return severanceRepository.save(s);
    }

    /** Artan oranlı GV'de {@code amount}'un {@code cumulativeBefore} üstüne eklenmesinin getirdiği vergi. */
    private static BigDecimal pct(BigDecimal amount, BigDecimal ratePct) {
        return amount.multiply(ratePct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** İzin kaleminin vergi kesintisi (gelir + damga). IK-06 öncesi kayıtlarda kırılım yok: brüt − net. */
    private static BigDecimal leaveTax(SeveranceCalculation s) {
        if (s.getUnusedLeaveIncomeTax() == null && s.getUnusedLeaveStampTax() == null) {
            return nz(s.getUnusedLeaveGross()).subtract(nz(s.getUnusedLeaveNet()));
        }
        return nz(s.getUnusedLeaveIncomeTax()).add(nz(s.getUnusedLeaveStampTax()));
    }

    /** İzin kaleminin SGK + işsizlik İŞÇİ payı (IK-06; eski kayıtlarda 0). */
    private static BigDecimal leaveEmployeeSgk(SeveranceCalculation s) {
        return nz(s.getUnusedLeaveSgkEmployee()).add(nz(s.getUnusedLeaveUnemploymentEmployee()));
    }

    /** İzin kaleminin SGK + işsizlik İŞVEREN payı (IK-06; eski kayıtlarda 0) - işveren gideri. */
    private static BigDecimal leaveEmployerSgk(SeveranceCalculation s) {
        return nz(s.getUnusedLeaveSgkEmployer()).add(nz(s.getUnusedLeaveUnemploymentEmployer()));
    }

    private static BigDecimal incrementalTax(BigDecimal cumulativeBefore, BigDecimal amount, String brackets) {
        return LegalPayrollEngine.progressiveIncomeTax(cumulativeBefore.add(amount), brackets)
                .subtract(LegalPayrollEngine.progressiveIncomeTax(cumulativeBefore, brackets))
                .max(BigDecimal.ZERO);
    }

    /** bkz. PROGRESS madde 239 FAZ 2 - DRAFT bir hesabı yevmiyeye aktarır (SEVERANCE_POSTED).
     * Şirkette HİÇ aktif "Personel Hesap Bağlantısı" eşleştirmesi yoksa (varsayılan, opt-in),
     * bugünkü (bu düzeltme ÖNCESİ) `PostingRuleEngine`/sabit 770.10-335.01-360.01 yoluna AYNEN
     * düşülür - sıfır regresyon garantisi (madde 238'in `PayrollService#postToFinance` İLE AYNI
     * gerekçe/desen). En az bir eşleştirme varsa kıdem/ihbar/izin brütü AYRI AYRI (madde 238'in
     * "pure split" deseniyle) {@link PayrollAccountRole#KIDEM_GIDERI}/{@link
     * PayrollAccountRole#IHBAR_GIDERI}/{@link PayrollAccountRole#TAZMINAT_IZIN_GIDERI} rollerine
     * çözülüp postalanır. */
    @Transactional
    public SeveranceCalculation post(Long companyId, Long userId, Long id) {
        SeveranceCalculation s = severanceRepository.findById(id)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Tazminat hesabı bulunamadı: id=" + id));
        if ("POSTED".equals(s.getStatus())) {
            throw new BusinessRuleViolationException("Bu tazminat hesabı zaten finansa aktarıldı");
        }

        JournalEntry entry = payrollAccountMappingResolverService.hasAnyMapping(companyId)
                ? postViaPayrollAccountMappings(companyId, userId, s)
                : postViaBulkRule(companyId, userId, s);

        s.setPostedJournalEntryId(entry.getId());
        s.setStatus("POSTED");
        return severanceRepository.save(s);
    }

    /** bkz. #post sınıf yorumu - eşleştirme yokken (varsayılan) bugünkü (bu düzeltme ÖNCESİ)
     * `PostingRuleEngine`/sabit 3-satırlık yolun AYNEN korunmuş hali. */
    private JournalEntry postViaBulkRule(Long companyId, Long userId, SeveranceCalculation s) {
        BigDecimal totalGross = s.getSeveranceGross().add(s.getNoticeGross()).add(s.getUnusedLeaveGross());
        BigDecimal totalTax = s.getSeveranceStampTax()
                .add(s.getNoticeIncomeTax()).add(s.getNoticeStampTax())
                .add(leaveTax(s));
        BigDecimal totalNet = s.getTotalNet();
        // test.md IK-06 - izin ücretinin SGK işçi payı kural fişinin (gider / net / vergi) DIŞINDA, SGK işveren payıyla
        // birlikte ayrı bir kayıtla Ödenecek SGK'ya yazılır: kural fişinin gider tutarı bu pay kadar azalır, ek kayıt
        // gideri (işçi + işveren payı) tamamlar. İzin SGK'sı yoksa (eski kayıt / izin yok) kural fişi birebir aynı.
        BigDecimal employeeSgk = leaveEmployeeSgk(s);
        BigDecimal employerSgk = leaveEmployerSgk(s);

        PostingContext ctx = PostingContext.builder()
                .companyId(companyId)
                .eventType(PostingEventType.SEVERANCE_POSTED)
                .sourceDocumentId(s.getId())
                .netTotal(totalGross.subtract(employeeSgk))
                .grandTotal(totalNet)
                .costTotal(totalTax)
                .entryDate(s.getExitDate())
                .createdBy(userId)
                .description("Kıdem/İhbar Tazminatı Tahakkuku - personel #" + s.getEmployeeId())
                .build();
        JournalEntry entry = journalPostingService.post(ctx);
        BigDecimal sgkTotal = employeeSgk.add(employerSgk);
        if (sgkTotal.signum() > 0) {
            String expense = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.SEVERANCE_EXPENSE);
            String sgkPayable = accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.PAYROLL_SGK_PAYABLE);
            financeJournalPostingService.post(companyId, s.getExitDate(), PostingEventType.SEVERANCE_POSTED, s.getId(),
                    "Kullanılmayan İzin Ücreti SGK (işçi + işveren) - personel #" + s.getEmployeeId(), userId,
                    java.util.List.of(FinanceJournalPostingService.Line.debit(expense, sgkTotal),
                            FinanceJournalPostingService.Line.credit(sgkPayable, sgkTotal)));
        }
        return entry;
    }

    /** bkz. #post sınıf yorumu - {@link PayrollAccountMappingResolverService}'in 3 katmanlı
     * (Personel → Departman → Şirket Geneli → kod içi son çare) önceliğine göre KENDİ JournalEntry'sini
     * inşa eder; {@code PostingRuleEngine}/{@code posting_rules} BİLİNÇLİ olarak BYPASS edilir
     * (madde 239 FAZ 1'in `DepreciationService#postPeriod`'daki AYNI gerekçesi). */
    private JournalEntry postViaPayrollAccountMappings(Long companyId, Long userId, SeveranceCalculation s) {
        accountingPeriodLockService.assertNotLocked(companyId, s.getExitDate());
        Employee employee = employeeRepository.findById(s.getEmployeeId())
                .orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + s.getEmployeeId()));
        Long deptDimId = employee.getDepartment() == null || employee.getDepartment().isBlank() ? null
                : payrollAccountMappingResolverService.resolveDepartmentDimensionId(companyId, employee.getDepartment());

        // bkz. postViaBulkRule İLE BİREBİR AYNI formül (regresyon paritesi) - kıdem damga +
        // ihbar gelir+damga + izin (brüt-net farkı = izin'in kendi gelir+damga vergisi).
        BigDecimal totalTax = nz(s.getSeveranceStampTax())
                .add(nz(s.getNoticeIncomeTax())).add(nz(s.getNoticeStampTax()))
                .add(leaveTax(s));

        Map<String, BigDecimal> debitByAccount = new LinkedHashMap<>();
        Map<String, BigDecimal> creditByAccount = new LinkedHashMap<>();
        addAmount(debitByAccount, resolve(companyId, PayrollAccountRole.KIDEM_GIDERI, employee, deptDimId), nz(s.getSeveranceGross()));
        addAmount(debitByAccount, resolve(companyId, PayrollAccountRole.IHBAR_GIDERI, employee, deptDimId), nz(s.getNoticeGross()));
        // test.md IK-06 - izin ücretinin SGK işveren payı da izin gideridir; işçi/işveren payları bordro SGK rollerine.
        addAmount(debitByAccount, resolve(companyId, PayrollAccountRole.TAZMINAT_IZIN_GIDERI, employee, deptDimId),
                nz(s.getUnusedLeaveGross()).add(leaveEmployerSgk(s)));
        addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.SGK_ISCI, employee, deptDimId), nz(s.getUnusedLeaveSgkEmployee()));
        addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.ISSIZLIK_ISCI, employee, deptDimId), nz(s.getUnusedLeaveUnemploymentEmployee()));
        addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.SGK_ISVEREN, employee, deptDimId), nz(s.getUnusedLeaveSgkEmployer()));
        addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.ISSIZLIK_ISVEREN, employee, deptDimId), nz(s.getUnusedLeaveUnemploymentEmployer()));
        addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.TAZMINAT_BORCLAR, employee, deptDimId), nz(s.getTotalNet()));
        addAmount(creditByAccount, resolve(companyId, PayrollAccountRole.TAZMINAT_VERGI, employee, deptDimId), totalTax);

        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(resilientJournalNumberService.next(companyId));
        entry.setEntryDate(s.getExitDate());
        entry.setEntryType(com.serp.domain.accounting.JournalEntryType.OTOMATIK);
        entry.setSourceEvent(PostingEventType.SEVERANCE_POSTED);
        entry.setSourceDocumentId(s.getId());
        entry.setDescription("Kıdem/İhbar Tazminatı Tahakkuku - personel #" + s.getEmployeeId());
        entry.setCreatedBy(userId);
        entry.setCreatedAt(LocalDateTime.now());
        entry.setStatus(com.serp.domain.accounting.JournalStatus.POSTED);
        debitByAccount.forEach((account, amount) -> {
            if (amount.signum() != 0) {
                entry.addLine(jline(account, amount, true));
            }
        });
        creditByAccount.forEach((account, amount) -> {
            if (amount.signum() != 0) {
                entry.addLine(jline(account, amount, false));
            }
        });
        entry.setVoucherType(journalVoucherTypeResolver.resolve(entry.getLines()));
        return journalEntryRepository.save(entry);
    }

    private String resolve(Long companyId, String baseCode, Employee employee, Long deptDimId) {
        return payrollAccountMappingResolverService.resolveOrDefault(companyId, baseCode, employee, deptDimId);
    }

    private static void addAmount(Map<String, BigDecimal> byAccount, String accountCode, BigDecimal amount) {
        if (accountCode == null || amount == null || amount.signum() == 0) {
            return;
        }
        byAccount.merge(accountCode, amount, BigDecimal::add);
    }

    private static JournalEntryLine jline(String accountCode, BigDecimal amount, boolean debit) {
        JournalEntryLine l = new JournalEntryLine();
        l.setAccountCode(accountCode);
        BigDecimal a = amount.abs().setScale(2, RoundingMode.HALF_UP);
        if (debit) {
            l.setDebit(a);
        } else {
            l.setCredit(a);
        }
        return l;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static int noticeWeeks(long totalDays) {
        if (totalDays < 183) return 2;        // < 6 ay
        if (totalDays < 548) return 4;        // 6 ay - 1,5 yıl
        if (totalDays < 1096) return 6;       // 1,5 - 3 yıl
        return 8;                             // > 3 yıl
    }
}
