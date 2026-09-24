package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingSide;
import com.serp.domain.accounting.VatRateAccountMapping;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.sales.Customer;
import com.serp.domain.user.UserRole;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.VatRateAccountMappingRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.PaymentController;
import com.serp.web.dto.PaymentDto;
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
 * bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" Bölüm B.2 - {@code {BANK_FEE_VAT_ACCOUNT}}
 * artık kendi yerel formülü ({@code "191." + oran}) yerine {@link VatRateAccountRouter}'ın
 * (Vergi Hesap Bağlantısı'ndaki {@code vat_rate_account_mappings} override'ı dahil) AYNI
 * override-önce-formüle-sonra mantığını kullanıyor - {@link
 * VatRateAccountMappingRoutingIntegrationTest} ile AYNI kurulum deseni.
 */
@SpringBootTest
@Transactional
class BankFeeVatAccountRoutingIntegrationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired private PaymentController paymentController;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private CashBankAccountRepository cashBankAccountRepository;
    @Autowired private JournalEntryRepository journalEntryRepository;
    @Autowired private VatRateAccountMappingRepository vatRateAccountMappingRepository;
    @Autowired private ChartOfAccountRepository chartOfAccountRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void bankFeeVatWithOverrideRoutesToCustomAccount() {
        authenticateAsCompany1();
        persistChartOfAccount("191.77", "İndirilecek KDV (Banka Masrafı - Özel)");
        persistMapping(20, "191.77");
        Customer customer = persistCustomer();
        CashBankAccount banka = persistBanka();

        PaymentDto response = paymentController.create(feeRequest(customer.getId(), banka.getId(), "20"), null);

        JournalEntry entry = journalEntryRepository.findById(response.getJournalEntryId()).orElseThrow();
        assertThat(entry.getLines()).anyMatch(l -> "191.77".equals(l.getAccountCode()));
        assertThat(entry.getLines()).noneMatch(l -> "191.20".equals(l.getAccountCode()));
    }

    @Test
    void bankFeeVatWithoutOverrideStillUsesFormula() {
        authenticateAsCompany1();
        // Bilinçli olarak HİÇBİR VatRateAccountMapping oluşturulmadı - eski formül (191.20)
        // AYNEN çalışmaya devam etmeli.
        Customer customer = persistCustomer();
        CashBankAccount banka = persistBanka();

        PaymentDto response = paymentController.create(feeRequest(customer.getId(), banka.getId(), "20"), null);

        JournalEntry entry = journalEntryRepository.findById(response.getJournalEntryId()).orElseThrow();
        assertThat(entry.getLines()).anyMatch(l -> "191.20".equals(l.getAccountCode()));
    }

    // ---------------------------------------------------------------------------------------

    private void persistMapping(int rate, String targetAccountCode) {
        // V226 mevcut şirkete standart oranlar için açık kayıt yazdığından: varsa güncelle, yoksa oluştur.
        VatRateAccountMapping m = vatRateAccountMappingRepository
                .findByCompanyIdAndBaseCodeAndRatePercentAndIsActiveTrue(COMPANY_ID, "191", rate)
                .orElseGet(VatRateAccountMapping::new);
        m.setCompanyId(COMPANY_ID);
        m.setBaseCode("191");
        m.setRatePercent(rate);
        m.setTargetAccountCode(targetAccountCode);
        m.setIsActive(true);
        vatRateAccountMappingRepository.save(m);
    }

    private void persistChartOfAccount(String code, String name) {
        if (chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY_ID, code).isPresent()) {
            return;
        }
        ChartOfAccount acc = new ChartOfAccount();
        acc.setCompanyId(COMPANY_ID);
        acc.setAccountCode(code);
        acc.setAccountName(name);
        acc.setParentCode("191");
        acc.setAccountLevel(AccountLevel.ALT_HESAP);
        acc.setAccountType("AKTIF");
        acc.setNormalBalance(PostingSide.DEBIT);
        acc.setIsActive(true);
        acc.setIsSelectable(true);
        chartOfAccountRepository.save(acc);
    }

    private PaymentDto feeRequest(Long customerId, Long cashBankAccountId, String bankFeeVatRate) {
        PaymentDto dto = new PaymentDto();
        dto.setPaymentType("ODEME");
        dto.setPaymentMethod("HAVALE_EFT");
        dto.setPartyType("CUSTOMER");
        dto.setPartyId(customerId);
        dto.setCashBankAccountId(cashBankAccountId);
        dto.setAmount(new BigDecimal("1000.00"));
        dto.setBankFeeAmount(new BigDecimal("10.00"));
        dto.setBankFeeVatRate(new BigDecimal(bankFeeVatRate));
        dto.setPaymentDate(LocalDate.now());
        return dto;
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY_ID);
        c.setCustomerCode("BFV-" + (seq++));
        c.setCompanyName("BFV Test Müşteri " + seq);
        return customerRepository.save(c);
    }

    private CashBankAccount persistBanka() {
        CashBankAccount a = new CashBankAccount();
        a.setCompanyId(COMPANY_ID);
        a.setAccountName("BFV Test Banka " + (seq++));
        a.setAccountType(AccountType.BANKA);
        a.setCurrency("TRY");
        a.setAccountCode("102.01");
        return cashBankAccountRepository.save(a);
    }

    private void authenticateAsCompany1() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY_ID, "bfv.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }
}
