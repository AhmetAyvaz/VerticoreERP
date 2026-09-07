package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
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
import com.serp.repository.WarehouseRepository;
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
 * bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003] / [TC-VERGI-046]) - KDV tevkifatı ve istisna
 * faturasının yevmiye (360.03 / 391 azalması / KDV'siz istisna) etkisi.
 */
@SpringBootTest
@Transactional
class Madde132WithholdingTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired UserRepository userRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void withholdingInvoice_reducesCollectible391_andKeepsBalanced() {
        mockOk();
        Long userId = user();
        Customer c = customer();
        Product p = product();
        Warehouse w = warehouse();

        // %20 KDV: 1 × 10000 = 10000 matrah + 2000 KDV. Tevkifat 9/10 (kod 611) → 1800 tevkif.
        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("FAT-WH-" + (seq++));
        inv.setCustomerId(c.getId());
        inv.setWarehouseId(w.getId());
        inv.setInvoiceDate(LocalDate.now());
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setSource(DocumentSource.STANDARD);
        inv.setInvoiceProfile("TEMEL_FATURA");
        inv.setInvoiceType("SATIS");
        inv.setNetTotal(new BigDecimal("10000.00"));
        inv.setVatTotal(new BigDecimal("2000.00"));
        inv.setGrandTotal(new BigDecimal("12000.00"));
        inv.setWithholdingTaxTotal(new BigDecimal("1800.00"));

        InvoiceItem it = new InvoiceItem();
        it.setProductId(p.getId());
        it.setQuantity(BigDecimal.ONE);
        it.setUnitPrice(new BigDecimal("10000.00"));
        it.setVatRate(new BigDecimal("20"));
        it.setWithholdingCode("611");
        it.setWithholdingNumerator(9);
        it.setWithholdingDenominator(10);
        it.setWithholdingTaxAmount(new BigDecimal("1800.00"));
        it.setLineTotal(new BigDecimal("12000.00"));
        it.setInvoice(inv);
        inv.getItems().add(it);
        Long invId = invoiceRepository.save(inv).getId();

        JournalEntry entry = lifecycle(invId, userId);
        List<JournalEntryLine> lines = entry.getLines();

        assertThat(sum(lines, true)).isEqualByComparingTo("10200.00");   // borç
        assertThat(sum(lines, false)).isEqualByComparingTo("10200.00");  // alacak
        // 120 = grand - tevkif = 12000 - 1800 = 10200
        assertLine(lines, "120.01", "10200.00", null);
        // 600.20 = matrah = 10000
        assertLine(lines, "600.20", null, "10000.00");
        // 391.20 = KDV - tevkif = 2000 - 1800 = 200 (satıcının GERÇEK yükümlülüğü)
        assertLine(lines, "391.20", null, "200.00");
    }

    @Test
    void exemptionInvoice_noVatLine_andBalanced() {
        mockOk();
        Long userId = user();
        Customer c = customer();
        Product p = product();
        Warehouse w = warehouse();

        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("FAT-IST-" + (seq++));
        inv.setCustomerId(c.getId());
        inv.setWarehouseId(w.getId());
        inv.setInvoiceDate(LocalDate.now());
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setSource(DocumentSource.STANDARD);
        inv.setInvoiceProfile("IHRACAT");
        inv.setInvoiceType("ISTISNA");
        inv.setTaxExemptionReasonCode("301");
        inv.setNetTotal(new BigDecimal("5000.00"));
        inv.setVatTotal(BigDecimal.ZERO);
        inv.setGrandTotal(new BigDecimal("5000.00"));

        InvoiceItem it = new InvoiceItem();
        it.setProductId(p.getId());
        it.setQuantity(BigDecimal.ONE);
        it.setUnitPrice(new BigDecimal("5000.00"));
        it.setVatRate(BigDecimal.ZERO);
        it.setTaxExemptionReasonCode("301");
        it.setLineTotal(new BigDecimal("5000.00"));
        it.setInvoice(inv);
        inv.getItems().add(it);
        Long invId = invoiceRepository.save(inv).getId();

        JournalEntry entry = lifecycle(invId, userId);
        List<JournalEntryLine> lines = entry.getLines();

        assertThat(sum(lines, true)).isEqualByComparingTo("5000.00");
        assertThat(sum(lines, false)).isEqualByComparingTo("5000.00");
        assertLine(lines, "120.01", "5000.00", null);
        assertThat(lines).noneMatch(l -> l.getAccountCode().startsWith("391"));
    }

    // ── helpers ──
    private JournalEntry lifecycle(Long invoiceId, Long userId) {
        salesInvoiceService.approve(invoiceId, userId);
        salesInvoiceService.sendToGib(invoiceId, userId);
        salesInvoiceService.confirmEfatura(invoiceId, userId);
        return journalEntryRepository.findAll().stream()
                .filter(e -> invoiceId.equals(e.getSourceDocumentId()))
                .findFirst().orElseThrow(() -> new AssertionError("yevmiye yok"));
    }

    private void mockOk() {
        when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    private static void assertLine(List<JournalEntryLine> lines, String acc, String debit, String credit) {
        assertThat(lines).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo(acc);
            if (debit != null) assertThat(l.getDebit()).isEqualByComparingTo(debit);
            if (credit != null) assertThat(l.getCredit()).isEqualByComparingTo(credit);
        });
    }

    private static BigDecimal sum(List<JournalEntryLine> lines, boolean debit) {
        return lines.stream().map(l -> debit ? l.getDebit() : l.getCredit())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Long user() {
        User u = new User();
        u.setCompanyId(COMPANY);
        u.setUsername("m132.wh." + (seq++));
        u.setFullName("M132");
        u.setRole(UserRole.MUHASEBECI);
        return userRepository.save(u).getId();
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M132-WH-" + (seq++));
        c.setCompanyName("M132 Musteri");
        return customerRepository.save(c);
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M132-WH-P-" + (seq++));
        p.setProductName("M132 Urun");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("10000"));
        p.setCurrentStock(new BigDecimal("100"));
        return productRepository.save(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M132 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
