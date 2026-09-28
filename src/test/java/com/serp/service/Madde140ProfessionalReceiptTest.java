package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.ProfessionalReceipt;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PostingRuleRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 140 - e-SMM/e-Müstahsil Makbuzu TASLAK→ONAY + parametrik posting_rules
 * motoru; Yevmiye Otomasyonu 500 hatası regresyonu (PERIOD_END_REFLECTION_POSTED enum kırığı).
 */
@SpringBootTest
@Transactional
class Madde140ProfessionalReceiptTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired ProfessionalReceiptService receiptService;
    @Autowired AccountRoleService accountRoleService;
    @Autowired CashBankAccountRepository cashBankAccountRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired PostingRuleRepository postingRuleRepository;
    @PersistenceContext EntityManager entityManager;

    private long seq = System.nanoTime() % 100000;

    private CashBankAccount cashAccount() {
        CashBankAccount acc = new CashBankAccount();
        acc.setCompanyId(COMPANY);
        acc.setAccountName("M140-KASA-" + (seq++));
        acc.setAccountType(AccountType.KASA);
        acc.setAccountCode("100.01");
        acc.setCurrentBalance(new BigDecimal("100000"));
        return cashBankAccountRepository.saveAndFlush(acc);
    }

    private ProfessionalReceipt draft(String type, String gross, Long cashAccountId) {
        ProfessionalReceipt r = new ProfessionalReceipt();
        r.setReceiptType(type);
        r.setPartyName("Test Taraf " + (seq++));
        r.setGrossAmount(new BigDecimal(gross));
        if ("SMM".equals(type)) {
            r.setVatRate(new BigDecimal("20")); // KDV oranı artık örtük varsayılan değil, açıkça verilir
        }
        r.setCashBankAccountId(cashAccountId);
        return receiptService.create(COMPANY, r, USER);
    }

    @Test
    void create_isDraft_noJournalNoBalanceEffect() {
        CashBankAccount acc = cashAccount();
        BigDecimal before = acc.getCurrentBalance();
        ProfessionalReceipt r = draft("MUSTAHSIL", "1000", acc.getId());

        assertThat(r.getStatus()).isEqualTo("DRAFT");
        assertThat(r.getJournalEntryId()).isNull();
        assertThat(cashBankAccountRepository.findById(acc.getId()).orElseThrow().getCurrentBalance()).isEqualByComparingTo(before);
    }

    @Test
    void approve_mustahsil_postsBalancedJournal() {
        CashBankAccount acc = cashAccount();
        ProfessionalReceipt r = draft("MUSTAHSIL", "1000", acc.getId());
        // varsayılan stopaj %2 -> 20; net = 980
        ProfessionalReceipt approved = receiptService.approve(COMPANY, r.getId(), USER);

        assertThat(approved.getStatus()).isEqualTo("POSTED");
        assertThat(approved.getWithholdingAmount()).isEqualByComparingTo("20.00");
        assertThat(approved.getNetPayable()).isEqualByComparingTo("980.00");

        JournalEntry e = journalEntryRepository.findById(approved.getJournalEntryId()).orElseThrow();
        List<JournalEntryLine> lines = e.getLines();
        BigDecimal debit = lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit).isEqualByComparingTo("1000.00");
        assertThat(lines).anyMatch(l -> "153.01".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("1000")) == 0);
        assertThat(lines).anyMatch(l -> "360.09".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("20")) == 0);
        assertThat(lines).anyMatch(l -> "100.01".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("980")) == 0);

        // bkz. memory "cashBankAccount atomik native UPDATE" - applyBalanceDelta AYNI
        // persistence context'teki `acc`'ı bayatlatır, yeniden okumadan önce temizlenmeli.
        entityManager.clear();
        assertThat(cashBankAccountRepository.findById(acc.getId()).orElseThrow().getCurrentBalance())
                .isEqualByComparingTo(new BigDecimal("100000").subtract(new BigDecimal("980")));
    }

    @Test
    void approve_smm_postsBalancedJournal() {
        CashBankAccount acc = cashAccount();
        ProfessionalReceipt r = draft("SMM", "1000", acc.getId());
        // varsayılan stopaj %20 -> 200; KDV %20 -> 200; net = 1000+200-200 = 1000
        ProfessionalReceipt approved = receiptService.approve(COMPANY, r.getId(), USER);

        assertThat(approved.getWithholdingAmount()).isEqualByComparingTo("200.00");
        assertThat(approved.getVatAmount()).isEqualByComparingTo("200.00");
        assertThat(approved.getNetPayable()).isEqualByComparingTo("1000.00");

        JournalEntry e = journalEntryRepository.findById(approved.getJournalEntryId()).orElseThrow();
        List<JournalEntryLine> lines = e.getLines();
        BigDecimal debit = lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit).isEqualByComparingTo("1200.00");
        assertThat(lines).anyMatch(l -> "770.30".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("1000")) == 0);
        assertThat(lines).anyMatch(l -> accountRoleService.require(1L, com.serp.domain.accounting.AccountRole.SMM_INPUT_VAT).equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("200")) == 0);
        assertThat(lines).anyMatch(l -> "360.09".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("200")) == 0);
        assertThat(lines).anyMatch(l -> "100.01".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("1000")) == 0);
    }

    @Test
    void cancel_reversesJournalAndBalance() {
        CashBankAccount acc = cashAccount();
        BigDecimal before = acc.getCurrentBalance();
        ProfessionalReceipt approved = receiptService.approve(COMPANY,
                draft("MUSTAHSIL", "500", acc.getId()).getId(), USER);

        ProfessionalReceipt cancelled = receiptService.cancel(COMPANY, approved.getId(), USER);
        assertThat(cancelled.getStatus()).isEqualTo("CANCELLED");
        assertThat(cancelled.getReversalEntryId()).isNotNull();
        entityManager.clear();
        assertThat(cashBankAccountRepository.findById(acc.getId()).orElseThrow().getCurrentBalance()).isEqualByComparingTo(before);

        JournalEntry rev = journalEntryRepository.findById(cancelled.getReversalEntryId()).orElseThrow();
        BigDecimal debit = rev.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = rev.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
    }

    @Test
    void onlyDraftCanBeApprovedOrDeleted_blocked() {
        CashBankAccount acc = cashAccount();
        ProfessionalReceipt approved = receiptService.approve(COMPANY,
                draft("MUSTAHSIL", "300", acc.getId()).getId(), USER);

        assertThrows(BusinessRuleViolationException.class, () -> receiptService.approve(COMPANY, approved.getId(), USER));
        assertThrows(BusinessRuleViolationException.class, () -> receiptService.delete(COMPANY, approved.getId()));
    }

    /** bkz. madde 140 bulgusu - V111'in seed'lediği PERIOD_END_REFLECTION_POSTED satırı enum'da
     * tanımsızken PostingRule.eventType (@Enumerated(STRING)) hydrate hatasıyla TÜM
     * findByCompanyId sorgusunu 500'e düşürüyordu (/accounting/posting-rules canlıda 500
     * veriyordu). Enum'a eklenince bu satır dahil TÜM kurallar sorunsuz yüklenir. */
    @Test
    void postingRulesRepository_findByCompanyId_doesNotThrow_afterPeriodEndEnumFix() {
        assertThat(postingRuleRepository.findByCompanyId(COMPANY))
                .anyMatch(r -> "PERIOD_END_REFLECTION_POSTED".equals(r.getEventType().name()))
                .anyMatch(r -> "PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED".equals(r.getEventType().name()))
                .anyMatch(r -> "PROFESSIONAL_RECEIPT_SMM_POSTED".equals(r.getEventType().name()));
    }
}
