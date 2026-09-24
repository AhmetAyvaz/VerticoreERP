package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.CustomerController;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm G - cari bakiyede döviz bazlı
 * kırılım. Doğrular: açık (KAPALI olmayan, remainingBalance {@literal >} 0) onaylı faturalar
 * KENDİ para birimlerinde gruplanıp toplanır; kapalı faturalar VE {@code Customer.balance}
 * (blended TL) hiç ETKİLENMEZ/kullanılmaz (salt gösterim, ayrı bir kaynak).
 */
@SpringBootTest
@Transactional
class CurrencyBalanceBreakdownIntegrationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired private CustomerRepository customerRepository;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private CustomerController customerController;

    private long seq = System.nanoTime() % 100000;

    @Test
    void groupsOpenInvoicesByCurrency_ignoresClosedOnesAndBlendedBalance() {
        authenticateAsCompany1();
        Customer customer = persistCustomer();
        persistApprovedInvoice(customer.getId(), "TRY", new BigDecimal("1000.00"), "ACIK");
        persistApprovedInvoice(customer.getId(), "USD", new BigDecimal("500.00"), "ACIK");
        persistApprovedInvoice(customer.getId(), "USD", new BigDecimal("250.00"), "ACIK");
        // Kapali fatura - kirilima HIC girmemeli.
        persistApprovedInvoice(customer.getId(), "EUR", new BigDecimal("999.00"), "KAPALI");

        Map<String, BigDecimal> result = customerController.balanceByCurrency(customer.getId());

        assertThat(result).hasSize(2);
        assertThat(result.get("TRY").doubleValue()).isCloseTo(1000.00, offset(0.001));
        assertThat(result.get("USD").doubleValue()).isCloseTo(750.00, offset(0.001));
        assertThat(result).doesNotContainKey("EUR");
    }

    // ---------------------------------------------------------------------------------------

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY_ID);
        c.setCustomerCode("CBB-" + (seq++));
        c.setCompanyName("CBB Test Müşteri " + seq);
        return customerRepository.save(c);
    }

    private Invoice persistApprovedInvoice(Long customerId, String currency, BigDecimal amount, String paymentStatus) {
        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY_ID);
        inv.setInvoiceNumber("CBB-FAT-" + (seq++));
        inv.setInvoiceDate(LocalDate.of(2026, 8, 14));
        inv.setStatus(DocumentStatus.APPROVED);
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setCustomerId(customerId);
        inv.setCurrency(currency);
        inv.setNetTotal(amount);
        inv.setVatTotal(BigDecimal.ZERO);
        inv.setGrandTotal(amount);
        inv.setPaymentStatus(paymentStatus);
        inv.setRemainingBalance("KAPALI".equals(paymentStatus) ? BigDecimal.ZERO : amount);
        return invoiceRepository.save(inv);
    }

    private void authenticateAsCompany1() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY_ID, "cbb.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }
}
