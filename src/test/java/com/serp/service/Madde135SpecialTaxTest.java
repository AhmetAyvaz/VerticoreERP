package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - ÖTV / Konaklama Vergisi çoklu vergi motoru.
 */
@SpringBootTest
@Transactional
class Madde135SpecialTaxTest {

    private static final Long COMPANY = 1L;

    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired UserRepository userRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired SalesInvoiceService salesInvoiceService;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void specialTaxCalculator_folds_otv_into_vat_base() {
        // net 1000, ÖTV %25 nispi = 250; KDV %20 = (1000+250)*0.20 = 250
        BigDecimal otv = SpecialTaxCalculator.lineSpecialTax(new BigDecimal("1000"), new BigDecimal("10"),
                new BigDecimal("25"), BigDecimal.ZERO);
        assertThat(otv).isEqualByComparingTo("250.00");
        assertThat(SpecialTaxCalculator.vatOnNetPlusSpecial(new BigDecimal("1000"), otv, new BigDecimal("20")))
                .isEqualByComparingTo("250.00");
        // maktu 5 TL/birim × 10 birim = 50 + nispi
        assertThat(SpecialTaxCalculator.lineSpecialTax(new BigDecimal("1000"), new BigDecimal("10"),
                BigDecimal.ZERO, new BigDecimal("5"))).isEqualByComparingTo("50.00");
        assertThat(SpecialTaxCalculator.accommodationTax(new BigDecimal("1000"), new BigDecimal("2")))
                .isEqualByComparingTo("20.00");
    }

    @Test
    void approval_posts_special_tax_reclassification_journal() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));

        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M135-" + (seq++));
        p.setProductName("ÖTV'li Ürün");
        p.setUnit("ADET");
        p.setIsSpecialTaxLiable(true);
        p.setSpecialTaxRate(new BigDecimal("25"));
        p = productRepository.save(p);

        User u = new User();
        u.setCompanyId(COMPANY);
        u.setUsername("m135." + (seq++));
        u.setFullName("M135");
        u.setRole(UserRole.MUHASEBECI);
        Long userId = userRepository.save(u).getId();

        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M135-" + (seq++));
        c.setCompanyName("Musteri");
        c = customerRepository.save(c);

        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("FAT-OTV-" + (seq++));
        inv.setCustomerId(c.getId());
        inv.setInvoiceDate(LocalDate.now());
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setSource(DocumentSource.STANDARD);
        inv.setInvoiceProfile("TEMEL_FATURA");
        inv.setInvoiceType("SATIS");
        // net(1000) + ÖTV(250) = 1250 matrah; KDV %20 = 250; genel = 1500
        inv.setNetTotal(new BigDecimal("1250.00"));
        inv.setVatTotal(new BigDecimal("250.00"));
        inv.setGrandTotal(new BigDecimal("1500.00"));
        inv.setSpecialTaxTotal(new BigDecimal("250.00"));
        inv.setAccommodationTaxRate(BigDecimal.ZERO);
        inv.setAccommodationTaxAmount(BigDecimal.ZERO);

        InvoiceItem it = new InvoiceItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("10"));
        it.setUnitPrice(new BigDecimal("100.00"));
        it.setVatRate(new BigDecimal("20"));
        it.setSpecialTaxAmount(new BigDecimal("250.00"));
        it.setLineTotal(new BigDecimal("1500.00"));
        it.setInvoice(inv);
        inv.getItems().add(it);
        Long invId = invoiceRepository.save(inv).getId();

        salesInvoiceService.approve(invId, userId);
        salesInvoiceService.sendToGib(invId, userId);
        salesInvoiceService.confirmEfatura(invId, userId);

        JournalEntry st = journalEntryRepository.findAll().stream()
                .filter(e -> invId.equals(e.getSourceDocumentId())
                        && e.getSourceEvent() == PostingEventType.SPECIAL_TAX_POSTED)
                .findFirst().orElseThrow(() -> new AssertionError("SPECIAL_TAX_POSTED yevmiyesi yok"));
        List<JournalEntryLine> lines = st.getLines();
        BigDecimal debit = lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(lines).anyMatch(l -> l.getAccountCode().equals("600.01") && l.getDebit().compareTo(new BigDecimal("250")) == 0);
        assertThat(lines).anyMatch(l -> l.getAccountCode().equals("360.05") && l.getCredit().compareTo(new BigDecimal("250")) == 0);
    }
}
