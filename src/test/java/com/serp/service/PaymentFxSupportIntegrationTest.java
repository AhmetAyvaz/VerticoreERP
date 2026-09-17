package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.report.ExchangeRate;
import com.serp.domain.sales.Customer;
import com.serp.domain.user.UserRole;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ExchangeRateRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.PaymentController;
import com.serp.web.dto.PaymentDto;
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
 * bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm E - Tahsilat/Ödeme'ye döviz desteği.
 * Doğrular: (1) dövizli Kasa/Banka hesabından yapılan bir tahsilatta hesap bakiyesi NATIVE
 * (döviz) tutarda hareket eder ({@link CashBankAccount#getCurrentBalance} - bkz.
 * FxRevaluationService "native para birimi" ilkesi), (2) carinin blended TL bakiyesi TL
 * karşılığı kadar hareket eder, (3) yevmiye fişi HER ZAMAN TL'dir, (4) iptal/ters kayıt HER
 * İKİ tarafı da (native hesap + TL cari) doğru tersine çevirir, (5) döviz POS/Kredi Kartı
 * bilinçli olarak reddedilir (Bölüm E kapsam dışı notu).
 */
@SpringBootTest
@Transactional
class PaymentFxSupportIntegrationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired private CustomerRepository customerRepository;
    @Autowired private CashBankAccountRepository cashBankAccountRepository;
    @Autowired private ExchangeRateRepository exchangeRateRepository;
    @Autowired private JournalEntryRepository journalEntryRepository;
    @Autowired private PaymentController paymentController;
    @Autowired private EntityManager entityManager;

    private long seq = System.nanoTime() % 100000;

    @Test
    void foreignCashAccountPayment_movesNativeBalanceButTlPartyBalance() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        CashBankAccount usdKasa = persistKasa("USD");
        LocalDate paymentDate = LocalDate.of(2026, 9, 10);
        seedRate("USD", paymentDate, "40.00");

        PaymentDto request = paymentRequest(customer.getId(), usdKasa.getId(), "100", paymentDate);
        PaymentDto response = paymentController.create(request, null);
        // bkz. Madde130E2EFindingsTest AYNI desen - applyBalanceDelta bulk/@Modifying UPDATE
        // (bkz. CashBankAccountRepository) 1. seviye önbelleği GÜNCELLEMEZ; aşağıdaki
        // findById'nin DB'den TAZE okuması için önbellek temizlenir.
        entityManager.flush();
        entityManager.clear();

        // Hesap bakiyesi NATIVE (100 USD) hareket eder - TL'ye çevrilmez.
        CashBankAccount reloaded = cashBankAccountRepository.findById(usdKasa.getId()).orElseThrow();
        assertThat(reloaded.getCurrentBalance()).isEqualByComparingTo("100");

        // Cari (blended TL) 100 USD * 40 = 4000 TL azalir (Tahsilat -> musteri borcu duser).
        Customer reloadedCustomer = customerRepository.findById(customer.getId()).orElseThrow();
        assertThat(reloadedCustomer.getBalance()).isEqualByComparingTo("-4000.00");

        assertThat(response.getCurrency()).isEqualTo("USD");
        assertThat(response.getExchangeRate()).isEqualByComparingTo("40.00");
        assertThat(response.getPartyAppliedAmount()).isEqualByComparingTo("4000.00");

        // Yevmiye fisi HER ZAMAN TL'dir.
        JournalEntry entry = journalEntryRepository.findById(response.getJournalEntryId()).orElseThrow();
        assertThat(entry.getLines()).allSatisfy(l -> {
            BigDecimal amt = l.getDebit().signum() > 0 ? l.getDebit() : l.getCredit();
            assertThat(amt).isEqualByComparingTo("4000.00");
        });
    }

    @Test
    void cancelForeignPayment_reversesBothNativeAndTlSides() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        CashBankAccount usdKasa = persistKasa("USD");
        LocalDate paymentDate = LocalDate.of(2026, 9, 11);
        seedRate("USD", paymentDate, "35.50");

        BigDecimal balanceBefore = customerRepository.findById(customer.getId()).orElseThrow().getBalance();
        PaymentDto response = paymentController.create(paymentRequest(customer.getId(), usdKasa.getId(), "200", paymentDate), null);

        paymentController.cancel(response.getId());
        entityManager.flush();
        entityManager.clear();

        CashBankAccount reloaded = cashBankAccountRepository.findById(usdKasa.getId()).orElseThrow();
        assertThat(reloaded.getCurrentBalance()).isEqualByComparingTo("0");

        Customer reloadedCustomer = customerRepository.findById(customer.getId()).orElseThrow();
        assertThat(reloadedCustomer.getBalance()).isEqualByComparingTo(balanceBefore == null ? BigDecimal.ZERO : balanceBefore);
    }

    @Test
    void tryAccountPayment_unaffectedByFxLogic() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        CashBankAccount tryKasa = persistKasa("TRY");

        PaymentDto response = paymentController.create(
                paymentRequest(customer.getId(), tryKasa.getId(), "500", LocalDate.of(2026, 9, 12)), null);
        entityManager.flush();
        entityManager.clear();

        assertThat(response.getCurrency()).isEqualTo("TRY");
        assertThat(response.getExchangeRate()).isNull();
        CashBankAccount reloaded = cashBankAccountRepository.findById(tryKasa.getId()).orElseThrow();
        assertThat(reloaded.getCurrentBalance()).isEqualByComparingTo("500");
        Customer reloadedCustomer = customerRepository.findById(customer.getId()).orElseThrow();
        assertThat(reloadedCustomer.getBalance()).isEqualByComparingTo("-500.00");
    }

    @Test
    void foreignPosAccount_rejectedByDesign() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        CashBankAccount usdPos = persistPos("USD");
        LocalDate paymentDate = LocalDate.of(2026, 9, 13);
        seedRate("USD", paymentDate, "40.00");

        PaymentDto request = new PaymentDto();
        request.setPaymentType("TAHSILAT");
        request.setPaymentMethod("KREDI_KARTI");
        request.setPartyType("CUSTOMER");
        request.setPartyId(customer.getId());
        request.setCashBankAccountId(usdPos.getId());
        request.setGrossAmount(new BigDecimal("100"));
        request.setPaymentDate(paymentDate);

        assertThatThrownBy(() -> paymentController.create(request, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Döviz POS");
    }

    // ---------------------------------------------------------------------------------------

    /** bkz. gercek, paylasilan dev DB - TCMB senkronizasyonu gecmis tarihler icin ZATEN kur
     * eklemis olabilir (bkz. ExchangeRateSyncScheduledJob) - bu yuzden upsert (yoksa ekle, varsa
     * GUNCELLE) yapilir, cakisma durumunda test hala KENDI beklenen kurunu kullanir. */
    private void seedRate(String code, LocalDate date, String rate) {
        ExchangeRate r = exchangeRateRepository.findByCurrencyCodeAndRateDate(code, date).orElseGet(ExchangeRate::new);
        r.setCurrencyCode(code);
        r.setRateDate(date);
        r.setSellingRate(new BigDecimal(rate));
        exchangeRateRepository.saveAndFlush(r);
    }

    private PaymentDto paymentRequest(Long customerId, Long cashBankAccountId, String amount, LocalDate date) {
        PaymentDto dto = new PaymentDto();
        dto.setPaymentType("TAHSILAT");
        dto.setPaymentMethod("NAKIT");
        dto.setPartyType("CUSTOMER");
        dto.setPartyId(customerId);
        dto.setCashBankAccountId(cashBankAccountId);
        dto.setAmount(new BigDecimal(amount));
        dto.setPaymentDate(date);
        return dto;
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY_ID);
        c.setCustomerCode("PFX-" + (seq++));
        c.setCompanyName("PFX Test Musteri " + seq);
        return customerRepository.save(c);
    }

    private CashBankAccount persistKasa(String currency) {
        CashBankAccount a = new CashBankAccount();
        a.setCompanyId(COMPANY_ID);
        a.setAccountName("PFX Test Kasa " + (seq++));
        a.setAccountType(AccountType.KASA);
        a.setCurrency(currency);
        a.setAccountCode("100.01");
        a.setCurrentBalance(BigDecimal.ZERO);
        return cashBankAccountRepository.save(a);
    }

    private CashBankAccount persistPos(String currency) {
        CashBankAccount a = new CashBankAccount();
        a.setCompanyId(COMPANY_ID);
        a.setAccountName("PFX Test POS " + (seq++));
        a.setAccountType(AccountType.POS);
        a.setCurrency(currency);
        a.setAccountCode("108.01");
        a.setCommissionRate(BigDecimal.ZERO);
        a.setCommissionVatRate(BigDecimal.ZERO);
        a.setCurrentBalance(BigDecimal.ZERO);
        return cashBankAccountRepository.save(a);
    }

    private void authenticateAsCompany1() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY_ID, "pfx.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }
}
