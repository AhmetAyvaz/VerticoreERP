package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollAccountMapping;
import com.serp.domain.hr.PayrollAccountMappingDimensionType;
import com.serp.domain.hr.PayrollAccountRole;
import com.serp.domain.hr.SeveranceCalculation;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PayrollAccountMappingRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 239 FAZ 2 - Kıdem/İhbar Tazminatı'nın "Personel Hesap Bağlantısı" (madde
 * 238) altyapısına bağlanması. En kritik doğrulama: eşleştirme yokken çıktı
 * {@link Madde132LegalPayrollTest#severance_computesKidemAndIhbar_withStampTaxOnly_forKidem}'teki
 * (bu düzeltme ÖNCESİ) davranışla BİREBİR aynı kalmalı (sabit 770.10/335.01/360.01); eşleştirme
 * varsa kıdem/ihbar/izin brütü AYRI AYRI çözülüp doğru hesaba düşmeli, fiş HER SENARYODA dengeli
 * olmalı.
 */
@SpringBootTest
@Transactional
class Madde239SeveranceAccountRoutingTest {

    private static final Long COMPANY = 1L;

    @Autowired SeveranceService severanceService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired PayrollAccountMappingRepository payrollAccountMappingRepository;

    private long seq = System.nanoTime() % 100000;

    private Employee newEmployee(LocalDate hireDate) {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("M239SV-" + (seq++));
        e.setFullName("Madde239 Tazminat Test Personeli");
        e.setHireDate(hireDate);
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("40000"));
        e.setBaseNetSalary(new BigDecimal("30000"));
        return e;
    }

    private BigDecimal totalDebit(JournalEntry entry) {
        return entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal totalCredit(JournalEntry entry) {
        return entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void noMappings_producesBalancedJournal_onBugunkuUcSabitHesaba() {
        Employee e = employeeRepository.save(newEmployee(LocalDate.of(2020, 1, 1)));

        SeveranceCalculation s = severanceService.calculate(COMPANY, 1L, new SeveranceService.Request(
                e.getId(), LocalDate.now(), "ISVEREN_FESHI", new BigDecimal("40000"), true, true, 5));
        SeveranceCalculation posted = severanceService.post(COMPANY, 1L, s.getId());
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        java.util.List<String> accounts = entry.getLines().stream().map(JournalEntryLine::getAccountCode).distinct().toList();
        // bkz. sınıf yorumu - eşleştirme yokken BUGÜNKÜ (bu düzeltme ÖNCESİ) 3 sabit hesaptan
        // BAŞKA hiçbir hesap görünmemeli (regresyon garantisi).
        assertThat(accounts).containsExactlyInAnyOrder("770.10", "335.01", "360.01");
    }

    @Test
    void personnelOverride_routesKidemAndIhbarToOwnAccounts_stayingBalanced() {
        Employee e = employeeRepository.save(newEmployee(LocalDate.of(2019, 1, 1)));

        PayrollAccountMapping kidemMapping = new PayrollAccountMapping();
        kidemMapping.setCompanyId(COMPANY);
        kidemMapping.setDimensionType(PayrollAccountMappingDimensionType.PERSONEL);
        kidemMapping.setDimensionValueId(e.getId());
        kidemMapping.setBaseCode(PayrollAccountRole.KIDEM_GIDERI);
        kidemMapping.setTargetAccountCode("999.KIDEM-GIDER");
        kidemMapping.setIsActive(true);
        payrollAccountMappingRepository.save(kidemMapping);

        PayrollAccountMapping ihbarMapping = new PayrollAccountMapping();
        ihbarMapping.setCompanyId(COMPANY);
        ihbarMapping.setDimensionType(PayrollAccountMappingDimensionType.PERSONEL);
        ihbarMapping.setDimensionValueId(e.getId());
        ihbarMapping.setBaseCode(PayrollAccountRole.IHBAR_GIDERI);
        ihbarMapping.setTargetAccountCode("999.IHBAR-GIDER");
        ihbarMapping.setIsActive(true);
        payrollAccountMappingRepository.save(ihbarMapping);

        SeveranceCalculation s = severanceService.calculate(COMPANY, 1L, new SeveranceService.Request(
                e.getId(), LocalDate.now(), "ISVEREN_FESHI", new BigDecimal("40000"), true, true, 0));
        SeveranceCalculation posted = severanceService.post(COMPANY, 1L, s.getId());
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();

        assertThat(totalDebit(entry)).isEqualByComparingTo(totalCredit(entry));
        JournalEntryLine kidemLine = entry.getLines().stream()
                .filter(l -> "999.KIDEM-GIDER".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("Kıdem gideri özel hesabı fişte yok"));
        assertThat(kidemLine.getDebit()).isEqualByComparingTo(s.getSeveranceGross());
        JournalEntryLine ihbarLine = entry.getLines().stream()
                .filter(l -> "999.IHBAR-GIDER".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("İhbar gideri özel hesabı fişte yok"));
        assertThat(ihbarLine.getDebit()).isEqualByComparingTo(s.getNoticeGross());
        // varsayılan 770.10 artık hiç görünmemeli (her iki gider bileşeni de özel hesaba yönlendirildi).
        assertThat(entry.getLines().stream().anyMatch(l -> "770.10".equals(l.getAccountCode()))).isFalse();
        // 335.01/360.01 hâlâ varsayılanda (bu testte eşleştirilmedi).
        assertThat(entry.getLines().stream().anyMatch(l -> "335.01".equals(l.getAccountCode()))).isTrue();
        assertThat(entry.getLines().stream().anyMatch(l -> "360.01".equals(l.getAccountCode()))).isTrue();
    }
}
