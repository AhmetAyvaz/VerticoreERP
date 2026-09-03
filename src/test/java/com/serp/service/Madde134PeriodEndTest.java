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
