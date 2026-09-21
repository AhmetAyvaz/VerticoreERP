package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.NoteRediscountRun;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.CheckDirection;
import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import com.serp.domain.finance.InstrumentType;
import com.serp.domain.finance.MealTicketProvider;
import com.serp.domain.finance.MealTicketSettlement;
import com.serp.domain.sales.PosReceipt;
import com.serp.domain.sales.PosReceiptPayment;
import com.serp.domain.sales.PosReceiptPaymentType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.MealTicketProviderRepository;
import com.serp.repository.PosReceiptPaymentRepository;
import com.serp.repository.PosReceiptRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008]) - dövizli çek/senet FX değerleme + senet reeskontu
 * + yemek çeki firması mutabakat/hakediş.
 */
@SpringBootTest
@Transactional
class Madde134CheckFxRediscountMealTest {

    private static final Long COMPANY = 1L;

    @Autowired FxRevaluationService fxRevaluationService;
    @Autowired NoteRediscountService noteRediscountService;
    @Autowired MealTicketReconciliationService mealTicketService;
    @Autowired CheckNoteRepository checkNoteRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired MealTicketProviderRepository mealTicketProviderRepository;
    @Autowired PosReceiptRepository posReceiptRepository;
    @Autowired PosReceiptPaymentRepository posReceiptPaymentRepository;
    @Autowired CashBankAccountRepository cashBankAccountRepository;

    private long seq = System.nanoTime() % 100000;

    private Long customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M134F-" + (seq++));
        c.setCompanyName("Musteri");
        return customerRepository.save(c).getId();
    }

    private CheckNote portfolioNote(InstrumentType type, CheckDirection dir, BigDecimal amount,
            LocalDate due, String currency, BigDecimal rate) {
        CheckNote cn = new CheckNote();
        cn.setCompanyId(COMPANY);
        cn.setInstrumentType(type);
        cn.setDirection(dir);
        cn.setPartyType(PartyType.CUSTOMER);
        cn.setPartyId(customer());
        cn.setInstrumentNumber("N-" + (seq++));
        cn.setDueDate(due);
        cn.setAmount(amount);
        cn.setCurrency(currency);
        cn.setExchangeRate(rate);
        cn.setStatus(CheckStatus.PORTFOYDE);
        cn.setCreatedAt(LocalDateTime.now());
        return checkNoteRepository.save(cn);
    }

    @Test
    void foreignCheck_appearsInFxRevaluationPreview() {
        portfolioNote(InstrumentType.CEK, CheckDirection.ALINAN, new BigDecimal("1000.00"),
                LocalDate.now().plusMonths(2), "USD", new BigDecimal("30.000000"));

        var lines = fxRevaluationService.preview(COMPANY, LocalDate.now());
        assertThat(lines).anyMatch(l -> "CHECK_NOTE".equals(l.getScope()) && "USD".equals(l.getCurrency()));
    }

    @Test
    void noteRediscount_postsBalancedReceivableEntry() {
        portfolioNote(InstrumentType.SENET, CheckDirection.ALINAN, new BigDecimal("12000.00"),
                LocalDate.now().plusDays(90), "TRY", null);

        var preview = noteRediscountService.preview(COMPANY, LocalDate.now(), new BigDecimal("42.0"));
        assertThat(preview).isNotEmpty();
        assertThat(preview.get(0).getRediscountAmount()).isGreaterThan(BigDecimal.ZERO);

        NoteRediscountRun draft = noteRediscountService.create(COMPANY, LocalDate.now(), new BigDecimal("42.0"), 1L);
        NoteRediscountRun run = noteRediscountService.post(COMPANY, draft.getId(), 1L);
        assertThat(run.getStatus()).isEqualTo("POSTED");

        JournalEntry e = journalEntryRepository.findAll().stream()
                .filter(j -> run.getId().equals(j.getSourceDocumentId())
                        && j.getSourceEvent() == PostingEventType.NOTE_REDISCOUNT_POSTED)
                .findFirst().orElseThrow(() -> new AssertionError("reeskont yevmiyesi yok"));
        List<JournalEntryLine> ls = e.getLines();
        BigDecimal debit = ls.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = ls.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(ls).anyMatch(l -> l.getAccountCode().startsWith("657") && l.getDebit().signum() > 0);
        assertThat(ls).anyMatch(l -> l.getAccountCode().equals("122.01") && l.getCredit().signum() > 0);
    }

    @Test
    void mealTicketSettlement_computesCommissionAndPostsBalanced() {
        MealTicketProvider p = new MealTicketProvider();
        p.setName("Sodexo " + (seq++));
        p.setCommissionRate(new BigDecimal("5.0"));   // %5 komisyon
        p.setCommissionVatRate(new BigDecimal("20"));
        p = mealTicketService.saveProvider(COMPANY, p);

        // Test kendi banka hesabını oluşturur (seed kasa/banka kayıtları V219 ile temizlendi; @Transactional → geri alınır).
        var bank = new com.serp.domain.finance.CashBankAccount();
        bank.setCompanyId(COMPANY);
        bank.setAccountName("Yemek Ceki Test Banka " + (seq++));
        bank.setAccountType(com.serp.domain.finance.AccountType.BANKA);
        bank.setCurrency("TRY");
        bank.setAccountCode("102.01");
        bank = cashBankAccountRepository.save(bank);

        // 2 adet yemek çeki tahsilatı: toplam 1000
        PosReceipt r = new PosReceipt();
        r.setCompanyId(COMPANY);
        r.setWarehouseId(1L);
        r.setCustomerId(customer());
        r.setReceiptNumber("POS-" + (seq++));
        r.setSaleDatetime(LocalDateTime.now().minusDays(1));
        r.setPaymentType(PosReceiptPaymentType.PARCALI);
        r.setNetTotal(new BigDecimal("833.33"));
        r.setVatTotal(new BigDecimal("166.67"));
        r.setGrandTotal(new BigDecimal("1000.00"));
        r.setCreatedAt(LocalDateTime.now());
        r = posReceiptRepository.save(r);

        for (BigDecimal amt : List.of(new BigDecimal("600.00"), new BigDecimal("400.00"))) {
            PosReceiptPayment pmt = new PosReceiptPayment();
            pmt.setCompanyId(COMPANY);
            pmt.setReceiptId(r.getId());
            pmt.setMethod("YEMEK_CEKI");
            pmt.setAmount(amt);
            pmt.setMealTicketProviderId(p.getId());
            posReceiptPaymentRepository.save(pmt);
        }

        LocalDate from = LocalDate.now().minusDays(7);
        LocalDate to = LocalDate.now();
        var preview = mealTicketService.preview(COMPANY, p.getId(), from, to);
        assertThat(preview.grossAmount()).isEqualByComparingTo("1000.00");
        assertThat(preview.commissionAmount()).isEqualByComparingTo("50.00");   // 1000 × %5
        assertThat(preview.commissionVat()).isEqualByComparingTo("10.00");      // 50 × %20
        assertThat(preview.netAmount()).isEqualByComparingTo("940.00");

        MealTicketSettlement s = mealTicketService.settle(COMPANY, p.getId(), from, to, bank.getId(), 1L);
        assertThat(s.getStatus()).isEqualTo("POSTED");

        JournalEntry e = journalEntryRepository.findById(s.getJournalEntryId()).orElseThrow();
        BigDecimal debit = e.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = e.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(e.getLines()).anyMatch(l -> l.getAccountCode().equals("108.02") && l.getCredit().signum() > 0);
        assertThat(e.getLines()).anyMatch(l -> l.getAccountCode().equals("653.02") && l.getDebit().signum() > 0);

        // bileşenler mutabakata girmiş sayılır → aynı dönem tekrar sıfır döner
        var second = mealTicketService.preview(COMPANY, p.getId(), from, to);
        assertThat(second.grossAmount()).isEqualByComparingTo("0.00");
    }
}
