package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.parameter.Numerator;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.NumeratorRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. test.md KAT-MUHASEBE-16 - yevmiye numaratör sayacı gerçek maksimumun gerisine düşerse
 * {@link ResilientJournalNumberService} numara üretmeden önce sayacı onarır; aksi halde her yeni
 * fiş {@code ux_journal_entries_number} ihlaline düşerdi. */
@SpringBootTest
@Transactional
class ResilientJournalNumberServiceTest {

    private static final Long COMPANY = 1L;

    @Autowired ResilientJournalNumberService service;
    @Autowired NumeratorRepository numeratorRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    @Test
    void driftedCounter_isHealedBeforeGeneratingNextNumber() {
        int year = LocalDate.now().getYear();

        // Gerçek maks. ekten AÇIKÇA yüksek bir fiş yaz (numaratörü ES GEÇ).
        long realMax = journalEntryRepository.maxEntryNumberNumericSuffix(COMPANY);
        long ahead = realMax + 500;
        JournalEntry planted = new JournalEntry();
        planted.setCompanyId(COMPANY);
        planted.setEntryNumber("YEV-" + year + "-" + String.format("%06d", ahead));
        planted.setEntryDate(LocalDate.now());
        planted.setEntryType(JournalEntryType.MAHSUP);
        planted.setStatus(JournalStatus.DRAFT);
        JournalEntryLine l1 = new JournalEntryLine();
        l1.setAccountCode("100.01");
        l1.setDebit(new BigDecimal("1"));
        l1.setCredit(BigDecimal.ZERO);
        JournalEntryLine l2 = new JournalEntryLine();
        l2.setAccountCode("600.01");
        l2.setDebit(BigDecimal.ZERO);
        l2.setCredit(new BigDecimal("1"));
        planted.addLine(l1);
        planted.addLine(l2);
        journalEntryRepository.saveAndFlush(planted);

        // Numaratör sayacını AÇIKÇA gerçek maks.'in (artık `ahead`) gerisine çek.
        Numerator num = numeratorRepository.findByCompanyIdAndObjectType(COMPANY, NumeratorObjectType.JOURNAL_ENTRY)
                .orElseThrow();
        num.setCurrentCounter(ahead - 10);
        num.setYearlyReset(false);
        numeratorRepository.saveAndFlush(num);

        // Self-heal: üretilen numara ZATEN VAR OLAN bir fişe çakışmamalı; sayaç `ahead`'in ötesine çekilir.
        String next = service.next(COMPANY);
        long nextSuffix = Long.parseLong(next.replaceAll(".*?(\\d+)$", "$1"));
        assertThat(nextSuffix).isGreaterThan(ahead);
        assertThat(journalEntryRepository.existsByCompanyIdAndEntryNumber(COMPANY, next)).isFalse();
    }
}
