package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.FixedAsset;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 239 FAZ 1 - Sabit Kıymet Amortismanı motor düzeltmesi. Bugüne kadar (bu
 * düzeltme ÖNCESİ) {@link DepreciationService#postPeriod} TÜM varlıkları sabit 770.20/257.01
 * hesabına postalıyordu, {@link FixedAsset}'in ZATEN VAR OLAN {@code expenseAccount}/
 * {@code accumDeprAccount} alanlarını hiç okumuyordu. En kritik doğrulama: tüm varlıklar
 * varsayılan hesaplardaysa (bkz. {@link Madde133DepreciationTest}) çıktı DEĞİŞMEMELİ; farklı
 * hesaplı varlıklar KENDİ hesaplarına, AYNI hesaba düşenler TEK satırda birleşerek postalanmalı.
 */
@SpringBootTest
@Transactional
class Madde239DepreciationAccountRoutingTest {

    private static final Long COMPANY = 1L;

    @Autowired DepreciationService depreciationService;

    private long seq = System.nanoTime() % 100000;

    private FixedAsset asset(String cost, String expenseAccount, String accumDeprAccount) {
        FixedAsset a = new FixedAsset();
        a.setAssetCode("M239FA-" + (seq++));
        a.setName("Demirbas");
        a.setDepreciationBasis("TFRS"); // aylık plan mekaniği
        a.setAcquisitionDate(LocalDate.of(2033, 1, 1));
        a.setAcquisitionCost(new BigDecimal(cost));
        a.setSalvageValue(BigDecimal.ZERO);
        a.setUsefulLifeYears(5);
        a.setMethod("STRAIGHT_LINE");
        if (expenseAccount != null) {
            a.setExpenseAccount(expenseAccount);
        }
        if (accumDeprAccount != null) {
            a.setAccumDeprAccount(accumDeprAccount);
        }
        return a;
    }

    @Test
    void customAssetAccounts_routeToOwnAccounts_andMergeByAccountCode_stayingBalanced() {
        // İki varlık AYNI özel hesaplara sahip (999.URETIM-AMORT/999.URETIM-BIRIKMIS) - birleşmeli.
        FixedAsset a1 = depreciationService.save(COMPANY, 1L, asset("60000", "999.URETIM-AMORT", "999.URETIM-BIRIKMIS"));
        FixedAsset a2 = depreciationService.save(COMPANY, 1L, asset("120000", "999.URETIM-AMORT", "999.URETIM-BIRIKMIS"));
        // üçüncü varlık FARKLI özel hesaba sahip - ayrı satırda kalmalı.
        FixedAsset a3 = depreciationService.save(COMPANY, 1L, asset("30000", "999.IDARI-AMORT", "999.IDARI-BIRIKMIS"));

        JournalEntry entry = depreciationService.postPeriod(COMPANY, 2033, 2, 1L);

        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);

        // a1 (1000/ay) + a2 (2000/ay) AYNI hesapta TEK satırda birleşmiş olmalı = 3000.
        JournalEntryLine uretimAmort = entry.getLines().stream()
                .filter(l -> "999.URETIM-AMORT".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("Üretim amortisman gideri hesabı fişte yok"));
        assertThat(uretimAmort.getDebit()).isEqualByComparingTo("3000.00");
        JournalEntryLine uretimBirikmis = entry.getLines().stream()
                .filter(l -> "999.URETIM-BIRIKMIS".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("Üretim birikmiş amortisman hesabı fişte yok"));
        assertThat(uretimBirikmis.getCredit()).isEqualByComparingTo("3000.00");

        // a3 (500/ay) AYRI bir hesapta, KENDİ satırında.
        JournalEntryLine idariAmort = entry.getLines().stream()
                .filter(l -> "999.IDARI-AMORT".equals(l.getAccountCode())).findFirst()
                .orElseThrow(() -> new AssertionError("İdari amortisman gideri hesabı fişte yok"));
        assertThat(idariAmort.getDebit()).isEqualByComparingTo("500.00");

        // sabit 770.20/257.01 bu dönemde HİÇ görünmemeli (tüm varlıklar özel hesaplı).
        assertThat(entry.getLines().stream().anyMatch(l -> "770.20".equals(l.getAccountCode()))).isFalse();
        assertThat(entry.getLines().stream().anyMatch(l -> "257.01".equals(l.getAccountCode()))).isFalse();

        assertThat(a1.getId()).isNotNull();
        assertThat(a2.getId()).isNotNull();
        assertThat(a3.getId()).isNotNull();
    }

    @Test
    void allDefaultAccounts_producesSameTwoLines_asBeforeFix_zeroRegression() {
        depreciationService.save(COMPANY, 1L, asset("60000", null, null));
        depreciationService.save(COMPANY, 1L, asset("30000", null, null));

        JournalEntry entry = depreciationService.postPeriod(COMPANY, 2033, 3, 1L);

        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);

        // bkz. sınıf yorumu - varsayılan hesaplardaki varlıklar TEK 770.20/257.01 çiftine birleşmeli
        // (bu düzeltme ÖNCESİ davranışla BİREBİR aynı - regresyon garantisi).
        java.util.List<String> accounts = entry.getLines().stream().map(JournalEntryLine::getAccountCode).distinct().toList();
        assertThat(accounts).containsExactlyInAnyOrder("770.20", "257.01");
    }
}
