package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.DepreciationScheduleEntry;
import com.serp.domain.accounting.FixedAsset;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** DENETIM B5: VUK 313-321 amortisman — mali yıl, tam yıl, hurda yok, kıst yalnız işaretli (binek oto). */
@SpringBootTest
@Transactional
class DepreciationVukTest {

    @Autowired DepreciationService depreciationService;

    private long seq = System.nanoTime() % 100000;

    private FixedAsset asset(String method, String cost, int life, LocalDate date, boolean prorata) {
        FixedAsset a = new FixedAsset();
        a.setAssetCode("VUK-" + (seq++));
        a.setName("Demirbas");
        a.setAcquisitionDate(date);
        a.setAcquisitionCost(new BigDecimal(cost));
        a.setSalvageValue(new BigDecimal("500")); // VUK'ta yok sayılmalı
        a.setUsefulLifeYears(life);
        a.setMethod(method);
        a.setDepreciationBasis("VUK");
        a.setProRataFirstYear(prorata);
        return a;
    }

    private static BigDecimal sum(List<DepreciationScheduleEntry> s) {
        return s.stream().map(DepreciationScheduleEntry::getDepreciationAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void straightLine_fullYearInAcquisitionYear_onlyLifeYears_noSalvage() {
        FixedAsset a = depreciationService.save(1L, 1L, asset("STRAIGHT_LINE", "50000", 5, LocalDate.of(2041, 9, 15), false));
        List<DepreciationScheduleEntry> s = depreciationService.schedule(a.getId());
        assertThat(s).hasSize(5);
        assertThat(s.get(0).getPeriodYear()).isEqualTo(2041); // iktisap yılı tam yıl
        assertThat(s.get(0).getDepreciationAmount()).isEqualByComparingTo("10000.00");
        assertThat(s.get(4).getPeriodYear()).isEqualTo(2045);
        assertThat(sum(s)).isEqualByComparingTo("50000.00"); // hurda düşülmedi
        assertThat(a.getSalvageValue()).isEqualByComparingTo("0");
    }

    @Test
    void proRata_bincek_startsFromAcquisitionMonth_andSpansLifePlusOneYear() {
        FixedAsset a = depreciationService.save(1L, 1L, asset("STRAIGHT_LINE", "60000", 5, LocalDate.of(2041, 7, 1), true));
        List<DepreciationScheduleEntry> s = depreciationService.schedule(a.getId());
        assertThat(s).hasSize(6);
        assertThat(s.get(0).getDepreciationAmount()).isEqualByComparingTo("6000.00"); // 12000 × 6/12 (Tem-Ara)
        assertThat(sum(s)).isEqualByComparingTo("60000.00");
    }

    @Test
    void declining_capped50_switchesToNormal_andFullyWritesOff() {
        FixedAsset a = depreciationService.save(1L, 1L, asset("DECLINING_BALANCE", "100000", 3, LocalDate.of(2041, 1, 1), false));
        a.setDecliningRate(new BigDecimal("90")); // %50 tavanı uygulanmalı
        a = depreciationService.save(1L, 1L, a);
        List<DepreciationScheduleEntry> s = depreciationService.schedule(a.getId());
        assertThat(s.get(0).getDepreciationAmount()).isEqualByComparingTo("50000.00");
        assertThat(sum(s)).isEqualByComparingTo("100000.00");
        assertThat(s.get(s.size() - 1).getBookValueAfter()).isEqualByComparingTo("0.00");
    }

    @Test
    void defaultBasisComesFromCompanyParameter() {
        FixedAsset raw = asset("STRAIGHT_LINE", "12000", 4, LocalDate.of(2041, 1, 1), false);
        raw.setDepreciationBasis(null);
        FixedAsset a = depreciationService.save(1L, 1L, raw);
        assertThat(a.getDepreciationBasis()).isEqualTo("VUK");
    }
}
