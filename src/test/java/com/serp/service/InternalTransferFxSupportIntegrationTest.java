package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.InternalTransfer;
import com.serp.domain.report.ExchangeRate;
import com.serp.domain.user.UserRole;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.ExchangeRateRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.security.AuthenticatedPrincipal;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm F - Kasa/Banka İç Transfer (Virman)
 * çapraz para birimi desteği. Doğrular: (1) aynı para birimli transferde eski davranış
 * DEĞİŞMEDİ (targetAmount yok sayılır, `amount` her iki tarafta da geçerli), (2) farklı para
 * birimli transferde targetAmount ZORUNLU, (3) her iki hesap da KENDİ native para biriminde
 * hareket eder, (4) yevmiye fişi HER ZAMAN TL'dir (kaynağın kendi kuru snapshot'ıyla), (5)
 * iptal/ters kayıt HER İKİ native tarafı da doğru tersine çevirir ve AYNI (snapshot) kuru
 * kullanır (rate drift riski yok).
 */
@SpringBootTest
@Transactional
class InternalTransferFxSupportIntegrationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired private InternalTransferService internalTransferService;
    @Autowired private CashBankAccountRepository cashBankAccountRepository;
    @Autowired private ExchangeRateRepository exchangeRateRepository;
    @Autowired private JournalEntryRepository journalEntryRepository;
    @Autowired private EntityManager entityManager;

    private long seq = System.nanoTime() % 100000;

    @Test
    void sameCurrencyTransfer_unaffectedByFxLogic() {
        authenticateAsCompany1();
        CashBankAccount source = persistKasa("TRY", "300");
        CashBankAccount target = persistKasa("TRY", "0");

        InternalTransfer saved = internalTransferService.create(
                COMPANY_ID, 1L, source.getId(), target.getId(), new BigDecimal("100"), null, LocalDate.of(2026, 9, 14), null);
        entityManager.flush();
        entityManager.clear();

        assertThat(saved.getTargetAmount()).isNull();
        assertThat(saved.getExchangeRate()).isNull();
        assertThat(cashBankAccountRepository.findById(source.getId()).orElseThrow().getCurrentBalance()).isEqualByComparingTo("200");
        assertThat(cashBankAccountRepository.findById(target.getId()).orElseThrow().getCurrentBalance()).isEqualByComparingTo("100");
    }

    @Test
    void crossCurrencyTransfer_withoutTargetAmount_rejected() {
        authenticateAsCompany1();
        CashBankAccount usdSource = persistKasa("USD", "1000");
        CashBankAccount tryTarget = persistKasa("TRY", "0");

        assertThatThrownBy(() -> internalTransferService.create(
                COMPANY_ID, 1L, usdSource.getId(), tryTarget.getId(), new BigDecimal("100"), null, LocalDate.of(2026, 9, 14), null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Hedef Tutar");
    }

    @Test
    void crossCurrencyTransfer_movesEachAccountInItsOwnNativeCurrency() {
        authenticateAsCompany1();
        CashBankAccount usdSource = persistKasa("USD", "1000");
        CashBankAccount tryTarget = persistKasa("TRY", "0");
        LocalDate transferDate = LocalDate.of(2026, 9, 15);
        seedRate("USD", transferDate, "40.00");

        InternalTransfer saved = internalTransferService.create(
                COMPANY_ID, 1L, usdSource.getId(), tryTarget.getId(), new BigDecimal("100"), new BigDecimal("4000"), transferDate, null);
        entityManager.flush();
        entityManager.clear();

        // Kaynak (USD) NATIVE 100 USD azalir, hedef (TRY) kullanicinin onayladigi 4000 TL artar.
        assertThat(cashBankAccountRepository.findById(usdSource.getId()).orElseThrow().getCurrentBalance()).isEqualByComparingTo("900");
        assertThat(cashBankAccountRepository.findById(tryTarget.getId()).orElseThrow().getCurrentBalance()).isEqualByComparingTo("4000");
        assertThat(saved.getTargetAmount()).isEqualByComparingTo("4000");
        assertThat(saved.getExchangeRate()).isEqualByComparingTo("40.00");

        // Yevmiye fisi HER ZAMAN TL'dir: kaynagin (USD) kendi kuruyla 100*40=4000 TL.
        JournalEntry entry = journalEntryRepository.findById(saved.getJournalEntryId()).orElseThrow();
        assertThat(entry.getLines()).allSatisfy(l -> {
            BigDecimal amt = l.getDebit().signum() > 0 ? l.getDebit() : l.getCredit();
            assertThat(amt).isEqualByComparingTo("4000.00");
        });
    }

    @Test
    void cancelCrossCurrencyTransfer_reversesBothNativeSidesExactly() {
        authenticateAsCompany1();
        CashBankAccount usdSource = persistKasa("USD", "1000");
        CashBankAccount eurTarget = persistKasa("EUR", "0");
        LocalDate transferDate = LocalDate.of(2026, 9, 16);
        seedRate("USD", transferDate, "40.00");

        InternalTransfer saved = internalTransferService.create(
                COMPANY_ID, 1L, usdSource.getId(), eurTarget.getId(), new BigDecimal("100"), new BigDecimal("90"), transferDate, null);

        internalTransferService.cancel(COMPANY_ID, saved.getId());
        entityManager.flush();
        entityManager.clear();

        assertThat(cashBankAccountRepository.findById(usdSource.getId()).orElseThrow().getCurrentBalance()).isEqualByComparingTo("1000");
        assertThat(cashBankAccountRepository.findById(eurTarget.getId()).orElseThrow().getCurrentBalance()).isEqualByComparingTo("0");
    }

    // ---------------------------------------------------------------------------------------

    private void seedRate(String code, LocalDate date, String rate) {
        ExchangeRate r = exchangeRateRepository.findByCurrencyCodeAndRateDate(code, date).orElseGet(ExchangeRate::new);
        r.setCurrencyCode(code);
        r.setRateDate(date);
        r.setSellingRate(new BigDecimal(rate));
        exchangeRateRepository.saveAndFlush(r);
    }

    private CashBankAccount persistKasa(String currency, String openingBalance) {
        long n = seq++;
        CashBankAccount a = new CashBankAccount();
        a.setCompanyId(COMPANY_ID);
        a.setAccountName("ITX Test Kasa " + n);
        a.setAccountType(AccountType.KASA);
        a.setCurrency(currency);
        // bkz. distinct hesap kodu - ayni yevmiye fisinde kaynak/hedef AYNI hesaba yazmasin.
        a.setAccountCode("100." + String.format("%02d", (n % 89) + 10));
        a.setCurrentBalance(new BigDecimal(openingBalance));
        return cashBankAccountRepository.save(a);
    }

    private void authenticateAsCompany1() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY_ID, "itx.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }
}
