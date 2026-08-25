package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.hr.PayrollPeriodStatus;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.JournalEntryRepository;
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
 * <p><b>SGK/Vergi oranları - bilinçli sadeleştirme:</b> gerçek Türk SGK primi (işveren payı
 * ~%22,5, tavan/taban sınırlı) ve gelir vergisi (dilimli/progresif) hesaplamaları bu ERP'nin
 * kapsamı DIŞINDADIR (bu projede zaten var olan KDV/muhasebe sadeleştirmeleriyle AYNI ilke -
 * bkz. PROGRESS.md'deki tekrarlanan "bilinçli kapsam kararı" notları). Bunun yerine {@code
 * HR_SGK_EMPLOYER_RATE} (varsayılan %22,5) ve {@code HR_INCOME_TAX_RATE} (varsayılan %15, tek
 * düz oran - gerçek gelir vergisi dilimlerinin YERİNE KULLANILMAZ) sistem parametreleriyle
 * SABİT ORANLI bir yaklaşık hesap yapılır; ileride gerçek bordro motoru eklenirse bu iki
 * parametre YERİNE geçecek şekilde tasarlanmıştır.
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
    private final JournalEntryRepository journalEntryRepository;
    private final DocumentSequenceService documentSequenceService;
    private final DocumentNumberingService documentNumberingService;

    public PayrollService(
            PayrollPeriodRepository payrollPeriodRepository,
            PayrollLineRepository payrollLineRepository,
            EmployeeRepository employeeRepository,
            LeaveRequestRepository leaveRequestRepository,
            LeaveCalendarService leaveCalendarService,
            SystemParameterService systemParameterService,
            JournalEntryRepository journalEntryRepository,
            DocumentSequenceService documentSequenceService,
            DocumentNumberingService documentNumberingService) {
        this.payrollPeriodRepository = payrollPeriodRepository;
        this.payrollLineRepository = payrollLineRepository;
        this.employeeRepository = employeeRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveCalendarService = leaveCalendarService;
        this.systemParameterService = systemParameterService;
        this.journalEntryRepository = journalEntryRepository;
        this.documentSequenceService = documentSequenceService;
        this.documentNumberingService = documentNumberingService;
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
        BigDecimal sgkRate = new BigDecimal(systemParameterService.getString(companyId, SGK_RATE_PARAM, "22.5"));
        BigDecimal taxRate = new BigDecimal(systemParameterService.getString(companyId, TAX_RATE_PARAM, "15"));

        BigDecimal grossBase = nz(line.getNetSalary()).add(nz(line.getOvertimeBonus()));
        BigDecimal sgkEmployer = grossBase.multiply(sgkRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal taxWithholding = grossBase.multiply(taxRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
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
        BigDecimal missingDays = overlapping.stream()
                // bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master
                // prompt - leaveType artık Java enum değil, master_data_items (HR_LEAVE_TYPE,
                // bkz. V49) tarafından beslenen bir kod (String); bu iki literal kod BİLİNÇLİ
                // olarak eski enum adlarının AYNISI (veri taşıma YOK) - admin'in Kurulum
                // ekranından eklediği YENİ izin türleri (bu iki kodun DIŞINDA) eksik gün
                // kesintisi TETİKLEMEZ (mevcut, DEĞİŞTİRİLMEYEN davranış).
                .filter(lr -> "UCRETSIZ".equals(lr.getLeaveType()) || "HASTALIK_RAPORU".equals(lr.getLeaveType()))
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

        JournalEntry entry = new JournalEntry();
        entry.setCompanyId(companyId);
        entry.setEntryNumber(nextEntryNumber(companyId));
        entry.setEntryDate(YearMonth.of(period.getPeriodYear(), period.getPeriodMonth()).atEndOfMonth());
        entry.setEntryType(JournalEntryType.OTOMATIK);
        entry.setSourceEvent(PostingEventType.HR_PAYROLL_POSTED);
        entry.setSourceDocumentId(period.getId());
        entry.setDescription("Toplu Maaş Tahakkuk Fişi (" + period.getPeriodYear() + "-" + String.format("%02d", period.getPeriodMonth()) + ")");
        entry.setCreatedBy(actingUserId);
        entry.setCreatedAt(LocalDateTime.now());
        entry.setStatus(JournalStatus.POSTED);

        // bkz. GÖREV bölüm 3.C - Borçlu 770.01 (Personel Giderleri, Brüt İşveren Maliyeti),
        // Alacaklı 335.01 (Personele Borçlar, Net Ödenecek) + 361.01 (SGK) + 360.01 (Vergi).
        addLineIfNonZero(entry, "770.01", "Toplu Maaş Tahakkuku - İşveren Maliyeti", totalEmployerCost, null);
        addLineIfNonZero(entry, "335.01", "Toplu Maaş Tahakkuku - Personele Borçlar", null, totalNetPayable);
        addLineIfNonZero(entry, "361.01", "Toplu Maaş Tahakkuku - SGK İşveren Payı", null, totalSgk);
        addLineIfNonZero(entry, "360.01", "Toplu Maaş Tahakkuku - Gelir/Damga Vergisi", null, totalTax);

        JournalEntry saved = journalEntryRepository.save(entry);

        period.setStatus(PayrollPeriodStatus.POSTED_TO_FINANCE);
        period.setPostedJournalEntryId(saved.getId());
        period.setPostedAt(LocalDateTime.now());
        return payrollPeriodRepository.save(period);
    }

    private void addLineIfNonZero(JournalEntry entry, String accountCode, String description, BigDecimal debit, BigDecimal credit) {
        BigDecimal amount = debit != null ? debit : credit;
        if (amount == null || amount.signum() == 0) {
            return;
        }
        JournalEntryLine line = new JournalEntryLine();
        line.setAccountCode(accountCode);
        line.setDescription(description);
        line.setDebit(debit == null ? BigDecimal.ZERO : debit);
        line.setCredit(credit == null ? BigDecimal.ZERO : credit);
        entry.addLine(line);
    }

    /** bkz. FiscalYearClosingService.nextEntryNumber() - AYNI paylaşılan "ACCT_JOURNAL"
     * sayacı (tek numaralandırma akışı). */
    private String nextEntryNumber(Long companyId) {
        long sequence = documentSequenceService.next(companyId, "ACCT_JOURNAL");
        return documentNumberingService.generate(companyId, "ACCT_JOURNAL_NUMBERING_FORMAT", "YEV", sequence);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
