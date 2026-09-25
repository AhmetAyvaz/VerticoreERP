package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.VatRateAccountMapping;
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
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.VatRateAccountMappingRepository;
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
 * bkz. "Hesap Eşleştirme Kuralları" - KDV Oranı × Taban Bazlı Hesap Yönlendirmesi - uçtan uca
 * doğrulama. {@link AccountMappingRuleIntegrationTest}/{@link SpecialTaxAccountRoutingIntegrationTest}
 * ile AYNI kurulum deseni (gerçek PostgreSQL, e-Fatura entegratörü mock'lanır, tam yaşam döngüsü
 * onay→GİB gönder→GİB onayı üzerinden yevmiye kaydı üretilir - onay anında DEĞİL,
 * {@code postApprovalJournalOnce} yalnızca {@code confirmEfatura}'da tetiklenir).
 */
@SpringBootTest
@Transactional
class VatRateAccountMappingRoutingIntegrationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired
    private SalesInvoiceService salesInvoiceService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private InvoiceRepository invoiceRepository;

    @Autowired
    private JournalEntryRepository journalEntryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private VatRateAccountMappingRepository vatRateAccountMappingRepository;

    @Autowired
    private ChartOfAccountRepository chartOfAccountRepository;

    @MockBean
    private EInvoiceIntegratorClient eInvoiceIntegratorClient;

    @Test
    void overriddenRateRoutesToCustomAccount_unmappedRateStillUsesFormula() {
        mockIntegratorSuccess();
        User approver = persistUser("vram.approver1");
        Customer customer = persistCustomer("VRAM-001");
        Warehouse warehouse = persistWarehouse();

        // bkz. sınıf yorumu - "600.99" test için hesap planına eklenen gerçekçi bir alt hesap.
        persistChartOfAccount("600.99", "Yurtiçi Satışlar (Özel - B Segmenti)");
        persistMapping("600", 20, "600.99");

        Product p20 = persistProduct("VRAM-P20", new BigDecimal("100"));
        Product p10 = persistProduct("VRAM-P10", new BigDecimal("100"));
        Warehouse w = warehouse;

        Invoice invoice = baseInvoice("VRAM-FAT-001", customer, w,
                new BigDecimal("200.00"), new BigDecimal("30.00"), new BigDecimal("230.00"));
        addItem(invoice, p20, "1", "100.00", "20");
        addItem(invoice, p10, "1", "100.00", "10");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId());
        List<JournalEntryLine> lines = entry.getLines();

        // %20'lik kalemin matrahı (100) artık 600.20 YERİNE 600.99'a yazıyor.
        assertLine(lines, "600.99", null, "100.00");
        assertThat(lines).noneMatch(l -> "600.20".equals(l.getAccountCode()));
        // eşleştirmesi OLMAYAN %10'luk kalem hâlâ formülle (600.10) yazıyor - fallback bozulmadı.
        assertLine(lines, "600.10", null, "100.00");
    }

    @Test
    void invalidOverrideAccountFallsBackToFormulaWithoutBreakingPosting() {
        mockIntegratorSuccess();
        User approver = persistUser("vram.approver2");
        Customer customer = persistCustomer("VRAM-002");
        Warehouse warehouse = persistWarehouse();

        // bkz. sınıf yorumu - servis katmanını (kayıt anında hesap planı doğrulaması yapar)
        // BİLİNÇLİ OLARAK atlayıp repository'ye doğrudan yazıyoruz: "eşleştirme tanımlandıktan
        // SONRA hedef hesap hesap planından silinirse ne olur" savunmacı senaryosunu test eder.
        persistMapping("600", 20, "600.98");

        Product product = persistProduct("VRAM-P20B", new BigDecimal("50"));
        Invoice invoice = baseInvoice("VRAM-FAT-002", customer, warehouse,
                new BigDecimal("50.00"), new BigDecimal("10.00"), new BigDecimal("60.00"));
        addItem(invoice, product, "1", "50.00", "20");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId());

        assertLine(entry.getLines(), "600.20", null, "50.00");
        assertThat(entry.getLines()).noneMatch(l -> "600.98".equals(l.getAccountCode()));
    }

    // ---------------------------------------------------------------------------------------

    private void persistMapping(String baseCode, int rate, String targetAccountCode) {
        // V226 backfill her oran için satır açtığından (tekil kısıt: şirket+ana hesap+oran) varsa güncellenir, yoksa eklenir.
        VatRateAccountMapping m = vatRateAccountMappingRepository.findByCompanyIdAndBaseCodeAndRatePercentAndIsActiveTrue(COMPANY_ID, baseCode, rate)
                .orElseGet(VatRateAccountMapping::new);
        m.setCompanyId(COMPANY_ID);
        m.setBaseCode(baseCode);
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
        acc.setParentCode("600");
        acc.setAccountLevel(com.serp.domain.accounting.AccountLevel.ALT_HESAP);
        acc.setAccountType("GELIR");
        acc.setNormalBalance(com.serp.domain.accounting.PostingSide.CREDIT);
        acc.setIsActive(true);
        acc.setIsSelectable(true);
        chartOfAccountRepository.save(acc);
    }

    private JournalEntry postViaFullLifecycle(Long invoiceId, Long userId) {
        salesInvoiceService.approve(invoiceId, userId);
        salesInvoiceService.sendToGib(invoiceId, userId);
        salesInvoiceService.confirmEfatura(invoiceId, userId);
        return journalEntryRepository.findAll().stream()
                .filter(e -> invoiceId.equals(e.getSourceDocumentId())
                        && e.getSourceEvent() == PostingEventType.SALES_INVOICE_APPROVED)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Yevmiye kaydi bulunamadı (source=" + invoiceId + ")"));
    }

    private void mockIntegratorSuccess() {
        org.mockito.Mockito.when(eInvoiceIntegratorClient.send(org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    private static void assertLine(List<JournalEntryLine> lines, String account, String debit, String credit) {
        assertThat(lines).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo(account);
            if (debit != null) {
                assertThat(l.getDebit()).isEqualByComparingTo(debit);
            }
            if (credit != null) {
                assertThat(l.getCredit()).isEqualByComparingTo(credit);
            }
        });
    }

    private Invoice baseInvoice(
            String number, Customer customer, Warehouse warehouse, BigDecimal net, BigDecimal vat, BigDecimal grand) {
        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY_ID);
        invoice.setInvoiceNumber(number);
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setInvoiceProfile("TEMEL_FATURA");
        invoice.setInvoiceType("SATIS");
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(grand);
        return invoice;
    }

    private void addItem(Invoice invoice, Product product, String qty, String unitPrice, String vatRate) {
        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal(qty));
        item.setUnitPrice(new BigDecimal(unitPrice));
        item.setVatRate(new BigDecimal(vatRate));
        BigDecimal net = new BigDecimal(qty).multiply(new BigDecimal(unitPrice));
        item.setLineTotal(net.add(net.multiply(new BigDecimal(vatRate)).movePointLeft(2)));
        item.setInvoice(invoice);
        invoice.getItems().add(item);
    }

    private User persistUser(String username) {
        User user = new User();
        user.setCompanyId(COMPANY_ID);
        user.setUsername(username);
        user.setFullName("Test Approver");
        user.setRole(UserRole.MUHASEBECI);
        return userRepository.save(user);
    }

    private Customer persistCustomer(String code) {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY_ID);
        customer.setCustomerCode(code);
        customer.setCompanyName("Test Müşteri " + code);
        return customerRepository.save(customer);
    }

    private Product persistProduct(String code, BigDecimal price) {
        Product product = new Product();
        product.setCompanyId(COMPANY_ID);
        product.setStockCode(code + "-" + System.nanoTime());
        product.setProductName("Test Urun " + code);
        product.setUnit("ADET");
        product.setSalesPrice(price);
        product.setCurrentStock(new BigDecimal("10"));
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY_ID);
        warehouse.setWarehouseName("Ana Depo VRAM Test " + System.nanoTime());
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
