package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.DepreciationScheduleEntry;
import com.serp.domain.accounting.FixedAsset;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-008]) - Sabit Kıymet + Amortisman motoru
 * (Eşit Tutarlı / Azalan Bakiyeler) + dönem sonu amortisman fişi (770.20 / 257.01).
 */
@SpringBootTest
@Transactional
class Madde133DepreciationTest {

    private static final Long COMPANY = 1L;

    @Autowired AccountRoleService accountRoleService;
    @Autowired DepreciationService depreciationService;
    @Autowired com.serp.repository.JournalEntryRepository journalEntryRepository;
    @Autowired com.serp.repository.SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    private void setParam(String key, String value) {
        var sp = systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key)
                .orElseGet(com.serp.domain.parameter.SystemParameter::new);
        sp.setCompanyId(COMPANY);
        sp.setParamKey(key);
        sp.setParamValue(value);
        sp.setDataType(com.serp.domain.parameter.ParameterDataType.STRING);
        sp.setModule("ACCOUNTING");
        systemParameterRepository.saveAndFlush(sp);
    }

    private FixedAsset asset(String method, String cost, int lifeYears) {
        FixedAsset a = new FixedAsset();
        a.setAssetCode("M133FA-" + (seq++));
        a.setName("Demirbas");
        a.setAcquisitionDate(LocalDate.of(2031, 1, 1));
        a.setAcquisitionCost(new BigDecimal(cost));
        a.setSalvageValue(BigDecimal.ZERO);
        a.setUsefulLifeYears(lifeYears);
        a.setMethod(method);
        a.setDepreciationBasis("TFRS"); // bu test aylık (TFRS) plan mekaniğini sınar; VUK: DepreciationVukTest
        return a;
    }

    @Test
    void straightLine_buildsMonthlySchedule_andPostsBalancedJournal() {
        FixedAsset a = depreciationService.save(COMPANY, 1L, asset("STRAIGHT_LINE", "60000", 5));

        List<DepreciationScheduleEntry> sched = depreciationService.schedule(a.getId());
        assertThat(sched).hasSize(60);
        assertThat(sched.get(0).getDepreciationAmount()).isEqualByComparingTo("1000.00"); // 60000 / 60
        assertThat(sched.get(0).getPeriodYear()).isEqualTo(2031);
        assertThat(sched.get(0).getPeriodMonth()).isEqualTo(1);
        assertThat(sched.get(59).getBookValueAfter()).isEqualByComparingTo("0.00");

        JournalEntry entry = depreciationService.postPeriod(COMPANY, 2031, 3, 1L);
        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(entry.getLines()).anyMatch(l -> l.getAccountCode().equals("770.20") && l.getDebit().signum() > 0);
        assertThat(entry.getLines()).anyMatch(l -> l.getAccountCode().equals("257.01") && l.getCredit().signum() > 0);
        // Bu ay bu varlıktan 1000; başka aktarılmamış varlık da olabilir → en az 1000.
        assertThat(debit).isGreaterThanOrEqualTo(new BigDecimal("1000.00"));

        // aktarılan satır posted=true, varlık birikmiş amortismanı arttı
        assertThat(depreciationService.schedule(a.getId()).stream()
                .filter(e -> e.getPeriodYear() == 2031 && e.getPeriodMonth() == 3).findFirst().orElseThrow().getPosted()).isTrue();
    }

    /** bkz. test.md HC-04 - elden çıkarma kâr hesabı artık parametrik (ASSET_DISPOSAL_GAIN rolü).
     * Hesap planını özelleştiren müşteri kendi kodunu kullanabilir. */
    @Test
    void dispose_usesRoleGainAccount_notHardcoded679_03() {
        // Muhasebe Hesap Tanımları: kâr hesabı artık "Varlık Satış Karı" rolünden gelir (679.02 hesap planında var).
        accountRoleService.assign(COMPANY, "ASSET_DISPOSAL_GAIN", "679.02", 1L);
        FixedAsset a = depreciationService.save(COMPANY, 1L, asset("STRAIGHT_LINE", "10000", 5));

        // net defter değeri 10000; 15000'e sat → 5000 kâr.
        FixedAsset disposed = depreciationService.dispose(
                COMPANY, a.getId(), LocalDate.of(2031, 6, 1), new BigDecimal("15000"), "102.01", 1L);

        JournalEntry entry = journalEntryRepository.findAll().stream()
                .filter(e -> e.getSourceEvent() == com.serp.domain.accounting.PostingEventType.ASSET_DISPOSAL_POSTED
                        && a.getId().equals(e.getSourceDocumentId()))
                .findFirst().orElseThrow();
        assertThat(entry.getLines()).anyMatch(l -> l.getAccountCode().equals("679.02") && l.getCredit().signum() > 0);
        assertThat(entry.getLines()).noneMatch(l -> l.getAccountCode().equals("679.03"));
        assertThat(disposed.getStatus()).isEqualTo("DISPOSED");
    }

    @Test
    void decliningBalance_firstYearHigherThanStraightLine() {
        FixedAsset a = depreciationService.save(COMPANY, 1L, asset("DECLINING_BALANCE", "100000", 5));
        List<DepreciationScheduleEntry> sched = depreciationService.schedule(a.getId());
        // rate = 2/5 = 0.40 → yıl 1 = 40000, aylık ~3333.33 (düz yöntemde 100000/60 = 1666.67 olurdu)
        BigDecimal year1 = sched.stream().filter(e -> e.getPeriodYear() == 2031)
                .map(DepreciationScheduleEntry::getDepreciationAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(year1).isEqualByComparingTo("40000.00");
        assertThat(sched.get(sched.size() - 1).getBookValueAfter()).isEqualByComparingTo("0.00");
    }
}
