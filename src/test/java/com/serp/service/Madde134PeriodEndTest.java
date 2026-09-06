package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.FixedAsset;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.accounting.PeriodEndClosing;
import com.serp.repository.FixedAssetRepository;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - Dönem sonu 7/A yansıtma + sonuç aktarımı +
 * VUK Mük.298 yeniden değerleme + duran varlık elden çıkarma (679/689).
 */
@SpringBootTest
@Transactional
class Madde134PeriodEndTest {

    private static final Long COMPANY = 1L;

    @Autowired PeriodEndClosingService periodEndClosingService;
    @Autowired DepreciationService depreciationService;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired FixedAssetRepository fixedAssetRepository;

    private long seq = System.nanoTime() % 100000;

    private void expense(String acc, String amount, LocalDate date) {
        JournalEntry e = new JournalEntry();
        e.setCompanyId(COMPANY);
        e.setEntryNumber("T-" + (seq++));
        e.setEntryDate(date);
        e.setEntryType(com.serp.domain.accounting.JournalEntryType.MAHSUP);
        e.setStatus(JournalStatus.POSTED);
        e.setCreatedAt(LocalDateTime.now());
        JournalEntryLine d = new JournalEntryLine();
        d.setAccountCode(acc);
        d.setDebit(new BigDecimal(amount));
        e.addLine(d);
        JournalEntryLine c = new JournalEntryLine();
        c.setAccountCode("100.01");
        c.setCredit(new BigDecimal(amount));
        e.addLine(c);
        journalEntryRepository.save(e);
    }

    @Test
    void reflection_transfersExpenseTo632_viaYansitma() {
        expense("770.01", "5000.00", LocalDate.of(2033, 5, 10));
        expense("770.20", "1200.00", LocalDate.of(2033, 5, 20));

        PeriodEndClosing run = periodEndClosingService.reflect(COMPANY, 2033, 5, 1L);
        JournalEntry entry = journalEntryRepository.findById(run.getJournalEntryId()).orElseThrow();
        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(run.getTotalAmount()).isEqualByComparingTo("6200.00");
        assertThat(entry.getLines()).anyMatch(l -> l.getAccountCode().equals("632.01") && l.getDebit().compareTo(new BigDecimal("6200.00")) == 0);
        assertThat(entry.getLines()).anyMatch(l -> l.getAccountCode().equals("770.01") && l.getCredit().compareTo(new BigDecimal("5000.00")) == 0);
        // 771 wash (borç = alacak)
        assertThat(entry.getLines()).filteredOn(l -> l.getAccountCode().equals("771.01")).hasSize(2);

        // geri alma
        PeriodEndClosing reversed = periodEndClosingService.reverse(COMPANY, run.getId(), 1L);
        assertThat(reversed.getStatus()).isEqualTo("REVERSED");
    }

    /** bkz. test.md 2. tur BUG-R2-001 - Sonuç Aktarımı P&L'i 690'a kapatıp bırakıyordu; 690
     * hiçbir motor tarafından özkaynağa taşınmadığından bilançoda orphan bakiye kalıyordu.
     * Artık fişin İÇİNDE 690 → 590/591 devri yapılır: 690 net SIFIR, sonuç 590/591'de. */
    @Test
    void resultTransfer_closes690IntoEquity_andBalances() {
        int y = 2032;
        int m = 7;
        // gelir 10.000 (600.01 alacak), gider 6.000 (770.01 borç) → net kâr 4.000
        JournalEntry rev = new JournalEntry();
        rev.setCompanyId(COMPANY);
        rev.setEntryNumber("T-" + (seq++));
        rev.setEntryDate(LocalDate.of(y, m, 8));
        rev.setEntryType(com.serp.domain.accounting.JournalEntryType.MAHSUP);
        rev.setStatus(JournalStatus.POSTED);
        rev.setCreatedAt(LocalDateTime.now());
        JournalEntryLine rd = new JournalEntryLine();
        rd.setAccountCode("100.01");
        rd.setDebit(new BigDecimal("10000.00"));
        rev.addLine(rd);
        JournalEntryLine rc = new JournalEntryLine();
        rc.setAccountCode("600.01");
        rc.setCredit(new BigDecimal("10000.00"));
        rev.addLine(rc);
        journalEntryRepository.save(rev);
        expense("770.01", "6000.00", LocalDate.of(y, m, 12));

        PeriodEndClosing run = periodEndClosingService.transferResult(COMPANY, y, m, 1L);
        JournalEntry e = journalEntryRepository.findById(run.getJournalEntryId()).orElseThrow();

        BigDecimal debit = e.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = e.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);

        // 690.01 fiş İÇİNDE net sıfır (hem borç hem alacak var)
        BigDecimal net690 = e.getLines().stream()
                .filter(l -> l.getAccountCode().equals("690.01"))
                .map(l -> nzt(l.getDebit()).subtract(nzt(l.getCredit())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(net690).isEqualByComparingTo("0.00");

        // net kâr 4.000 → 590.01 alacak
        assertThat(e.getLines()).anyMatch(l -> l.getAccountCode().equals("590.01")
                && l.getCredit() != null && l.getCredit().compareTo(new BigDecimal("4000.00")) == 0);
        // P&L hesapları kapandı
        assertThat(e.getLines()).anyMatch(l -> l.getAccountCode().equals("600.01") && nzt(l.getDebit()).signum() > 0);
        assertThat(e.getLines()).anyMatch(l -> l.getAccountCode().equals("770.01") && nzt(l.getCredit()).signum() > 0);

        periodEndClosingService.reverse(COMPANY, run.getId(), 1L);
    }

    private static BigDecimal nzt(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    @Test
    void assetDisposal_booksGain_679_andBalances() {
        FixedAsset a = new FixedAsset();
        a.setCompanyId(COMPANY);
        a.setAssetCode("M134D-" + (seq++));
        a.setName("Elden Cikan");
        a.setAcquisitionDate(LocalDate.of(2030, 1, 1));
        a.setAcquisitionCost(new BigDecimal("100000"));
        a.setUsefulLifeYears(5);
        a.setAssetAccount("254.01");
        a.setAccumulatedDepreciation(new BigDecimal("30000"));
        Long id = depreciationService.save(COMPANY, 1L, a).getId();

        FixedAsset disposed = depreciationService.dispose(COMPANY, id, LocalDate.of(2033, 6, 1),
                new BigDecimal("80000"), "100.01", 1L);
        assertThat(disposed.getStatus()).isEqualTo("DISPOSED");

        JournalEntry entry = journalEntryRepository.findAll().stream()
                .filter(e -> e.getSourceEvent() == com.serp.domain.accounting.PostingEventType.ASSET_DISPOSAL_POSTED
                        && id.equals(e.getSourceDocumentId()))
                .findFirst().orElseThrow();
        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        // netBook = 70000, proceeds 80000 → kâr 10000 → 679.03
        assertThat(entry.getLines()).anyMatch(l -> l.getAccountCode().equals("679.03") && l.getCredit().compareTo(new BigDecimal("10000.00")) == 0);
        assertThat(entry.getLines()).anyMatch(l -> l.getAccountCode().equals("254.01") && l.getCredit().compareTo(new BigDecimal("100000.00")) == 0);
    }

    @Test
    void assetRevaluation_writesIncreaseTo522_andBalances() {
        FixedAsset a = new FixedAsset();
        a.setCompanyId(COMPANY);
        a.setAssetCode("M134R-" + (seq++));
        a.setName("Yeniden Degerlenen");
        a.setAcquisitionDate(LocalDate.of(2030, 1, 1));
        a.setAcquisitionCost(new BigDecimal("100000"));
        a.setUsefulLifeYears(5);
        a.setAssetAccount("253.01");
        a.setAccumulatedDepreciation(new BigDecimal("40000"));
        Long id = depreciationService.save(COMPANY, 1L, a).getId();

        FixedAsset rv = depreciationService.revalue(COMPANY, id, new BigDecimal("50"), LocalDate.of(2033, 12, 31), 1L);
        assertThat(rv.getAcquisitionCost()).isEqualByComparingTo("150000.00");
        assertThat(rv.getAccumulatedDepreciation()).isEqualByComparingTo("60000.00");

        JournalEntry entry = journalEntryRepository.findAll().stream()
                .filter(e -> e.getSourceEvent() == com.serp.domain.accounting.PostingEventType.ASSET_REVALUATION_POSTED
                        && id.equals(e.getSourceDocumentId()))
                .findFirst().orElseThrow();
        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(entry.getLines()).anyMatch(l -> l.getAccountCode().equals("522.01") && l.getCredit().compareTo(new BigDecimal("30000.00")) == 0);
    }
}
