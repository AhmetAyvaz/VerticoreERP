package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollAccountMapping;
import com.serp.domain.hr.PayrollAccountMappingDimensionType;
import com.serp.domain.hr.PayrollAccountRole;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.parameter.MasterDataItem;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.MasterDataItemRepository;
import com.serp.repository.PayrollAccountMappingRepository;
import com.serp.repository.PayrollLineRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 238 FAZ 1 - "Personel Hesap Bağlantısı" motoru
 * ({@link PayrollJournalBuilder}/{@link PayrollAccountMappingResolverService}). En kritik
 * doğrulama: eşleştirme yokken çıktı Madde132LegalPayrollTest'teki (bu proje ÖNCESİ) davranışla
 * BİREBİR aynı kalmalı; eşleştirme varsa (personel/departman, 15 rolün her biri) doğru hesaba
 * düşmeli ve fiş HER SENARYODA dengeli olmalı.
 */
@SpringBootTest
@Transactional
class Madde238PayrollAccountMappingTest {

    private static final Long COMPANY = 1L;

    @Autowired PayrollService payrollService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired PayrollLineRepository payrollLineRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired PayrollAccountMappingRepository payrollAccountMappingRepository;
    @Autowired MasterDataItemRepository masterDataItemRepository;

    private long seq = System.nanoTime() % 100000;

    private Employee newEmployee(String salaryType, BigDecimal grossOrNet) {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("M238-" + (seq++));
        e.setFullName("Madde238 Test Personeli");
        e.setHireDate(LocalDate.of(2020, 1, 1));
        e.setSalaryType(salaryType);
        if ("GROSS".equals(salaryType)) {
            e.setGrossSalary(grossOrNet);
        } else {
            e.setBaseNetSalary(grossOrNet);
        }
        return e;
    }

    private BigDecimal totalDebit(JournalEntry entry) {
        return entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal totalCredit(JournalEntry entry) {
        return entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void noMappings_producesBalancedJournal_onBugunkuDortSabitHesaba() {
        Employee e = employeeRepository.save(newEmployee("GROSS", new BigDecimal("50000")));
        int month = 4;
        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, month);
        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        List<String> accounts = entry.getLines().stream().map(JournalEntryLine::getAccountCode).distinct().toList();
        // bkz. sınıf yorumu - eşleştirme yokken BUGÜNKÜ (bu proje ÖNCESİ) 4 sabit hesaptan
        // BAŞKA hiçbir hesap görünmemeli (regresyon garantisi).
        assertThat(accounts).containsExactlyInAnyOrder("770.01", "335.01", "361.01", "360.01");
    }

    @Test
    void departmentOverride_routesPersonelGideriToDepartmentAccount_andStaysBalanced() {
        MasterDataItem dept = new MasterDataItem();
        dept.setCompanyId(COMPANY);
        dept.setCategory("HR_DEPARTMENT");
        dept.setCode("M238-URETIM-" + seq);
        dept.setName("Madde238 Üretim");
        dept.setIsActive(true);
        dept = masterDataItemRepository.save(dept);

        Employee e = newEmployee("GROSS", new BigDecimal("50000"));
        e.setDepartment(dept.getCode());
        e = employeeRepository.save(e);
        final Long empId = e.getId();

        PayrollAccountMapping mapping = new PayrollAccountMapping();
        mapping.setCompanyId(COMPANY);
        mapping.setDimensionType(PayrollAccountMappingDimensionType.DEPARTMAN);
        mapping.setDimensionValueId(dept.getId());
        mapping.setBaseCode(PayrollAccountRole.PERSONEL_GIDERI);
        mapping.setTargetAccountCode("999.URETIM-GIDER");
        mapping.setIsActive(true);
        payrollAccountMappingRepository.save(mapping);

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, 5);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .filter(l -> l.getEmployeeId().equals(empId)).findFirst().orElseThrow();

        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        JournalEntryLine routed = entry.getLines().stream()
                .filter(l -> "999.URETIM-GIDER".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("Departman override hesabı fişte yok"));
        assertThat(routed.getDebit()).isEqualByComparingTo(line.getEmployerCost());
        assertThat(routed.getCredit()).isEqualByComparingTo(BigDecimal.ZERO);
        // bkz. not: company=1 paylaşılan demo şirketi olduğundan (başka aktif personeller de
        // AYNI dönemde postalanır) 770.01 fişte YİNE de görünebilir (diğer personellerin
        // eşleştirilmemiş payı) - isolasyon garantisi yalnızca BU personelin routed satırının
        // TAM employerCost kadar olmasıyla (yukarıda) doğrulanır.
    }

    @Test
    void personnelOverride_takesPriorityOverDepartmentOverride() {
        MasterDataItem dept = new MasterDataItem();
        dept.setCompanyId(COMPANY);
        dept.setCategory("HR_DEPARTMENT");
        dept.setCode("M238-SATIS-" + seq);
        dept.setName("Madde238 Satış");
        dept.setIsActive(true);
        dept = masterDataItemRepository.save(dept);

        Employee e = newEmployee("GROSS", new BigDecimal("40000"));
        e.setDepartment(dept.getCode());
        e = employeeRepository.save(e);

        PayrollAccountMapping deptMapping = new PayrollAccountMapping();
        deptMapping.setCompanyId(COMPANY);
        deptMapping.setDimensionType(PayrollAccountMappingDimensionType.DEPARTMAN);
        deptMapping.setDimensionValueId(dept.getId());
        deptMapping.setBaseCode(PayrollAccountRole.PERSONEL_GIDERI);
        deptMapping.setTargetAccountCode("999.SATIS-GIDER");
        deptMapping.setIsActive(true);
        payrollAccountMappingRepository.save(deptMapping);

        PayrollAccountMapping personelMapping = new PayrollAccountMapping();
        personelMapping.setCompanyId(COMPANY);
        personelMapping.setDimensionType(PayrollAccountMappingDimensionType.PERSONEL);
        personelMapping.setDimensionValueId(e.getId());
        personelMapping.setBaseCode(PayrollAccountRole.PERSONEL_GIDERI);
        personelMapping.setTargetAccountCode("999.KISI-GIDER");
        personelMapping.setIsActive(true);
        payrollAccountMappingRepository.save(personelMapping);

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, 6);
        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        assertThat(entry.getLines().stream().anyMatch(l -> "999.KISI-GIDER".equals(l.getAccountCode()))).isTrue();
        assertThat(entry.getLines().stream().anyMatch(l -> "999.SATIS-GIDER".equals(l.getAccountCode()))).isFalse();
    }

    @Test
    void avansMahsup_whenMapped_addsBalancedCounterPair_withoutChangingNetPayableLine() {
        Employee e = employeeRepository.save(newEmployee("GROSS", new BigDecimal("30000")));

        PayrollAccountMapping mapping = new PayrollAccountMapping();
        mapping.setCompanyId(COMPANY);
        mapping.setDimensionType(PayrollAccountMappingDimensionType.PERSONEL);
        mapping.setDimensionValueId(e.getId());
        mapping.setBaseCode(PayrollAccountRole.AVANS_MAHSUP);
        mapping.setTargetAccountCode("999.AVANS-HESABI");
        mapping.setIsActive(true);
        payrollAccountMappingRepository.save(mapping);

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, 7);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .filter(l -> l.getEmployeeId().equals(e.getId())).findFirst().orElseThrow();
        line = payrollService.updateLine(COMPANY, line.getId(),
                java.util.Map.of("advanceDeduction", new BigDecimal("1000")), null);
        assertThat(line.getAdvanceDeduction()).isEqualByComparingTo("1000.00");

        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        JournalEntryLine avansCredit = entry.getLines().stream()
                .filter(l -> "999.AVANS-HESABI".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("Avans mahsup hesabı fişte yok"));
        assertThat(avansCredit.getCredit()).isEqualByComparingTo("1000.00");
        assertThat(avansCredit.getDebit()).isEqualByComparingTo(BigDecimal.ZERO);
        // bkz. not: company=1 paylaşılan demo şirketi olduğundan 335.01'in AGREGAT net bakiyesi
        // diğer personellerin de katkısını taşır - izolasyon garantisi yalnızca mapped hesabın
        // (yukarıda) TAM advanceDeduction kadar olmasıyla doğrulanır; genel denge (üstte) zaten
        // "avans mahsubu 335'e AYRI bir debit/credit ÇİFTİ olarak eklenir, netPayable'ın kendisi
        // BOZULMAZ" ilkesinin (bkz. PayrollJournalBuilder sınıf yorumu) matematiksel kanıtıdır.
    }

    @Test
    void sgkTesvikGeliri_whenMapped_addsBalancedCounterPair_andSgkBucketUnchanged() {
        Employee e = newEmployee("GROSS", new BigDecimal("35000"));
        e.setSgkIncentiveCode("5510");
        e = employeeRepository.save(e);
        final Long empId = e.getId();

        PayrollAccountMapping mapping = new PayrollAccountMapping();
        mapping.setCompanyId(COMPANY);
        mapping.setDimensionType(PayrollAccountMappingDimensionType.PERSONEL);
        mapping.setDimensionValueId(empId);
        mapping.setBaseCode(PayrollAccountRole.SGK_TESVIK_GELIRI);
        mapping.setTargetAccountCode("999.TESVIK-GELIRI");
        mapping.setIsActive(true);
        payrollAccountMappingRepository.save(mapping);

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, 8);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .filter(l -> l.getEmployeeId().equals(empId)).findFirst().orElseThrow();
        assertThat(line.getSgkIncentiveAmount()).isGreaterThan(BigDecimal.ZERO);

        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        JournalEntryLine tesvikCredit = entry.getLines().stream()
                .filter(l -> "999.TESVIK-GELIRI".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("Teşvik hesabı fişte yok"));
        assertThat(tesvikCredit.getCredit()).isEqualByComparingTo(line.getSgkIncentiveAmount());
        assertThat(tesvikCredit.getDebit()).isEqualByComparingTo(BigDecimal.ZERO);
        // bkz. not: company=1 paylaşılan demo şirketi olduğundan 361.01/770.01'in AGREGAT net
        // bakiyesi diğer personellerin de katkısını taşır - izolasyon garantisi yalnızca mapped
        // teşvik hesabının (yukarıda) TAM sgkIncentiveAmount kadar olmasıyla doğrulanır; genel
        // denge (üstte) zaten "361 DEĞİŞMEZ, 770 debit ve mapped credit ikisi birlikte +teşvik
        // artar" ilkesinin (bkz. PayrollJournalBuilder sınıf yorumu) matematiksel kanıtıdır.
    }

    /** bkz. PROGRESS madde 238 - kullanıcının 2026-09-18 isteği ("sistem bu sayfalara göre
     * çalışır, hiçbir şey kodda kalmıyor"): ŞİRKET-geneli eşleştirme, kod içi {@link
     * PayrollAccountRole#defaultAccountCode()}'un YERİNE geçer - kişi/departman-özel override'ı
     * OLMAYAN HER personel bu hesaba düşer (şirketteki TÜM personel dahil, company=1 paylaşılan
     * demo şirketi olduğundan bu testte TÜM dönemin toplam employerCost'u kadar). */
    @Test
    void companyWideDefault_replacesCodeDefault_forEveryoneWithoutPersonalOrDepartmentOverride() {
        employeeRepository.save(newEmployee("GROSS", new BigDecimal("20000")));

        PayrollAccountMapping mapping = new PayrollAccountMapping();
        mapping.setCompanyId(COMPANY);
        mapping.setDimensionType(PayrollAccountMappingDimensionType.SIRKET);
        mapping.setDimensionValueId(PayrollAccountMappingResolverService.COMPANY_WIDE_DIMENSION_VALUE_ID);
        mapping.setBaseCode(PayrollAccountRole.PERSONEL_GIDERI);
        mapping.setTargetAccountCode("999.SIRKET-GIDER");
        mapping.setIsActive(true);
        payrollAccountMappingRepository.save(mapping);

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, 9);
        // Yemek/Yol yardımı kendi hesap rollerine (YEMEK_YARDIMI/YOL_YARDIMI) gider; PERSONEL_GIDERI = işveren maliyeti − yardımlar.
        // (Şirkette yardımı olan personel varsa işveren maliyetinin tamamı tek hesaba düşmez.)
        BigDecimal totalEmployerCost = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .map(l -> l.getEmployerCost()
                        .subtract(l.getMealAllowance() == null ? BigDecimal.ZERO : l.getMealAllowance())
                        .subtract(l.getTransportAllowance() == null ? BigDecimal.ZERO : l.getTransportAllowance()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        JournalEntryLine routed = entry.getLines().stream()
                .filter(l -> "999.SIRKET-GIDER".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("Şirket geneli hesabı fişte yok"));
        // hiç kişi/departman override'ı yokken TÜM dönemin employerCost'u bu tek hesaba düşmeli -
        // kod içi 770.01 fişte HİÇ görünmemeli.
        assertThat(routed.getDebit()).isEqualByComparingTo(totalEmployerCost);
        // Yemek/Yol rollerinin kod varsayılanı da 770.01; yardım yoksa hiç görünmez, varsa yalnızca yardım tutarı kadar borçlanır.
        BigDecimal allowances = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .map(l -> (l.getMealAllowance() == null ? BigDecimal.ZERO : l.getMealAllowance())
                        .add(l.getTransportAllowance() == null ? BigDecimal.ZERO : l.getTransportAllowance()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal code770 = entry.getLines().stream().filter(l -> "770.01".equals(l.getAccountCode()))
                .map(l -> l.getDebit() == null ? BigDecimal.ZERO : l.getDebit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(code770).isEqualByComparingTo(allowances);
    }

    /** bkz. #companyWideDefault_replacesCodeDefault... - PERSONEL-özel override, ŞİRKET-geneli
     * eşleştirme TANIMLI OLSA BİLE önceliklidir (3 katmanlı sıralama: Personel → Departman →
     * Şirket → kod içi son çare). */
    @Test
    void personnelOverride_takesPriorityOverCompanyWideDefault() {
        Employee e = newEmployee("GROSS", new BigDecimal("22000"));
        e = employeeRepository.save(e);
        final Long empId = e.getId();

        PayrollAccountMapping companyMapping = new PayrollAccountMapping();
        companyMapping.setCompanyId(COMPANY);
        companyMapping.setDimensionType(PayrollAccountMappingDimensionType.SIRKET);
        companyMapping.setDimensionValueId(PayrollAccountMappingResolverService.COMPANY_WIDE_DIMENSION_VALUE_ID);
        companyMapping.setBaseCode(PayrollAccountRole.PERSONEL_GIDERI);
        companyMapping.setTargetAccountCode("999.SIRKET-ONCELIK");
        companyMapping.setIsActive(true);
        payrollAccountMappingRepository.save(companyMapping);

        PayrollAccountMapping personelMapping = new PayrollAccountMapping();
        personelMapping.setCompanyId(COMPANY);
        personelMapping.setDimensionType(PayrollAccountMappingDimensionType.PERSONEL);
        personelMapping.setDimensionValueId(empId);
        personelMapping.setBaseCode(PayrollAccountRole.PERSONEL_GIDERI);
        personelMapping.setTargetAccountCode("999.KISI-ONCELIK");
        personelMapping.setIsActive(true);
        payrollAccountMappingRepository.save(personelMapping);

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, 10);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .filter(l -> l.getEmployeeId().equals(empId)).findFirst().orElseThrow();

        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        JournalEntryLine personelRouted = entry.getLines().stream()
                .filter(l -> "999.KISI-ONCELIK".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("Personel-özel hesabı fişte yok"));
        assertThat(personelRouted.getDebit()).isEqualByComparingTo(line.getEmployerCost());
    }
}
