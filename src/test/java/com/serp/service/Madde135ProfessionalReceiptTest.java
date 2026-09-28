package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.finance.ProfessionalReceipt;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-SMM / e-Müstahsil Makbuzu + GVK 94 stopajı.
 * bkz. PROGRESS madde 140 - {@code create()} artık DRAFT bırakır (yevmiye YOK); bu testler
 * TASLAK→ONAY akışına uyarlandı ({@code service.approve(...)} eklendi). Ek TASLAK/parametrik
 * motor senaryoları için bkz. {@link Madde140ProfessionalReceiptTest}.
 */
@SpringBootTest
@Transactional
class Madde135ProfessionalReceiptTest {

    private static final Long COMPANY = 1L;

    @Autowired ProfessionalReceiptService service;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired CashBankAccountRepository cashBankAccountRepository;

    /** Test kendi banka hesabını oluşturur (seed kasa/banka kayıtları V219 ile temizlendi; @Transactional → geri alınır). */
    private Long bankId() {
        com.serp.domain.finance.CashBankAccount a = new com.serp.domain.finance.CashBankAccount();
        a.setCompanyId(COMPANY);
        a.setAccountName("Makbuz Test Banka " + System.nanoTime());
        a.setAccountType(com.serp.domain.finance.AccountType.BANKA);
        a.setCurrency("TRY");
        a.setAccountCode("102.01");
        return cashBankAccountRepository.save(a).getId();
    }

    @Test
    void smm_receipt_posts_balanced_journal_with_gvk94_withholding_and_vat() {
        ProfessionalReceipt r = new ProfessionalReceipt();
        r.setReceiptType("SMM");
        r.setPartyName("Av. Test");
        r.setReceiptDate(LocalDate.now());
        r.setGrossAmount(new BigDecimal("1000.00"));   // %20 stopaj = 200, %20 KDV = 200
        r.setVatRate(new BigDecimal("20"));
        r.setCashBankAccountId(bankId());

        ProfessionalReceipt draft = service.create(COMPANY, r, 1L);
        assertThat(draft.getStatus()).isEqualTo("DRAFT");
        assertThat(draft.getWithholdingAmount()).isEqualByComparingTo("200.00");
        assertThat(draft.getVatAmount()).isEqualByComparingTo("200.00");
        assertThat(draft.getNetPayable()).isEqualByComparingTo("1000.00"); // 1000 + 200 - 200

        ProfessionalReceipt saved = service.approve(COMPANY, draft.getId(), 1L);
        JournalEntry e = journalEntryRepository.findById(saved.getJournalEntryId()).orElseThrow();
        List<JournalEntryLine> lines = e.getLines();
        BigDecimal debit = lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(lines).anyMatch(l -> l.getAccountCode().equals("770.30") && l.getDebit().compareTo(new BigDecimal("1000")) == 0);
        assertThat(lines).anyMatch(l -> l.getAccountCode().equals("360.09") && l.getCredit().compareTo(new BigDecimal("200")) == 0);
    }

    @Test
    void mustahsil_receipt_no_vat_deducts_gvk94() {
        ProfessionalReceipt r = new ProfessionalReceipt();
        r.setReceiptType("MUSTAHSIL");
        r.setPartyName("Çiftçi Test");
        r.setReceiptDate(LocalDate.now());
        r.setGrossAmount(new BigDecimal("5000.00"));   // %2 stopaj = 100
        r.setCashBankAccountId(bankId());

        ProfessionalReceipt draft = service.create(COMPANY, r, 1L);
        assertThat(draft.getStatus()).isEqualTo("DRAFT");
        assertThat(draft.getWithholdingAmount()).isEqualByComparingTo("100.00");
        assertThat(draft.getVatAmount()).isEqualByComparingTo("0.00");
        assertThat(draft.getNetPayable()).isEqualByComparingTo("4900.00");

        ProfessionalReceipt saved = service.approve(COMPANY, draft.getId(), 1L);
        JournalEntry e = journalEntryRepository.findById(saved.getJournalEntryId()).orElseThrow();
        BigDecimal debit = e.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = e.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(e.getLines()).anyMatch(l -> l.getAccountCode().equals("153.01") && l.getDebit().compareTo(new BigDecimal("5000")) == 0);

        ProfessionalReceipt cancelled = service.cancel(COMPANY, saved.getId(), 1L);
        assertThat(cancelled.getStatus()).isEqualTo("CANCELLED");
        assertThat(cancelled.getReversalEntryId()).isNotNull();
    }
}
