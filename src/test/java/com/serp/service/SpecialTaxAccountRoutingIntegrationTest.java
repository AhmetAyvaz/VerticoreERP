package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.SpecialTaxDefinition;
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
import com.serp.repository.SpecialTaxDefinitionRepository;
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
 * bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV Hesap Yönlendirmesi - uçtan uca doğrulama.
 * {@link AccountMappingRuleIntegrationTest} ile AYNI kurulum deseni (gerçek PostgreSQL, e-Fatura
 * entegratörü mock'lanır, tam yaşam döngüsü onay→GİB gönder→GİB onayı üzerinden yevmiye kaydı
 * üretilir - ÖTV posting'i {@code confirmEfatura}'da tetiklenir, onay anında DEĞİL).
 */
@SpringBootTest
@Transactional
class SpecialTaxAccountRoutingIntegrationTest {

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
    private SpecialTaxDefinitionRepository specialTaxDefinitionRepository;

    @Autowired
    private ChartOfAccountRepository chartOfAccountRepository;

    @MockBean
    private EInvoiceIntegratorClient eInvoiceIntegratorClient;

    @Test
    void twoDefinitionsWithDifferentAccountsRouteSeparately() {
        mockIntegratorSuccess();
        User approver = persistUser("stax.approver1");
        Customer customer = persistCustomer("STAX-001");
        Warehouse warehouse = persistWarehouse();

        // bkz. sınıf yorumu - "120.02" (Faz 1'de kullanılan gerçek örnek hesap) yerine burada
        // gerçekten var olan iki farklı TDHP hesabı kullanılır: 360.05 (varsayılan) VE 360.07
        // (yeni - test için oluşturulur, hesap planına eklenir).
        persistChartOfAccount("360.07", "ÖTV Karşılığı Borçlar (B Tipi)");

        SpecialTaxDefinition defA = persistSpecialTaxDefinition("STAX-A", "360.05");
        SpecialTaxDefinition defB = persistSpecialTaxDefinition("STAX-B", "360.07");

        Invoice invoice = baseInvoice("STAX-FAT-001", customer, warehouse,
                new BigDecimal("200.00"), new BigDecimal("40.00"), new BigDecimal("240.00"));
        addSpecialTaxItem(invoice, "AMR-A", new BigDecimal("100.00"), defA.getCode(), new BigDecimal("10.00"));
        addSpecialTaxItem(invoice, "AMR-B", new BigDecimal("100.00"), defB.getCode(), new BigDecimal("20.00"));
        invoice.setSpecialTaxTotal(new BigDecimal("30.00"));
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId(), PostingEventType.SPECIAL_TAX_POSTED);
        List<JournalEntryLine> lines = entry.getLines();

        assertLine(lines, "360.05", null, "10.00");
        assertLine(lines, "360.07", null, "20.00");
    }

    @Test
    void definitionWithoutAccountCodeStillPostsToDefaultAccount() {
        mockIntegratorSuccess();
        User approver = persistUser("stax.approver2");
        Customer customer = persistCustomer("STAX-002");
        Warehouse warehouse = persistWarehouse();
        // Bilinçli olarak accountCode TANIMLANMADI.
        SpecialTaxDefinition def = persistSpecialTaxDefinition("STAX-C", null);

        Invoice invoice = baseInvoice("STAX-FAT-002", customer, warehouse,
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"));
        addSpecialTaxItem(invoice, "AMR-C", new BigDecimal("100.00"), def.getCode(), new BigDecimal("15.00"));
        invoice.setSpecialTaxTotal(new BigDecimal("15.00"));
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId(), PostingEventType.SPECIAL_TAX_POSTED);

        assertLine(entry.getLines(), "360.05", null, "15.00");
    }

    @Test
    void invalidAccountCodeFallsBackToDefaultWithoutBreakingPosting() {
        mockIntegratorSuccess();
        User approver = persistUser("stax.approver3");
        Customer customer = persistCustomer("STAX-003");
        Warehouse warehouse = persistWarehouse();
        // bkz. sınıf yorumu - servis katmanını (kayıt anında hesap planı doğrulaması yapar)
        // BİLİNÇLİ OLARAK atlayıp repository'ye doğrudan yazıyoruz: "eşleştirme tanımlandıktan
        // SONRA hedef hesap hesap planından silinirse ne olur" savunmacı senaryosunu test eder.
        SpecialTaxDefinition def = new SpecialTaxDefinition();
        def.setCompanyId(COMPANY_ID);
        def.setCode("STAX-D");
        def.setName("Test ÖTV D");
        def.setRatePercent(BigDecimal.ZERO);
        def.setFixedAmount(BigDecimal.ZERO);
        def.setAccountCode("360.99");
        def.setIsActive(true);
        specialTaxDefinitionRepository.save(def);

        Invoice invoice = baseInvoice("STAX-FAT-003", customer, warehouse,
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"));
        addSpecialTaxItem(invoice, "AMR-D", new BigDecimal("100.00"), def.getCode(), new BigDecimal("12.00"));
        invoice.setSpecialTaxTotal(new BigDecimal("12.00"));
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId(), PostingEventType.SPECIAL_TAX_POSTED);

        assertLine(entry.getLines(), "360.05", null, "12.00");
        assertThat(entry.getLines()).noneMatch(l -> "360.99".equals(l.getAccountCode()));
    }

    // ---------------------------------------------------------------------------------------

    private SpecialTaxDefinition persistSpecialTaxDefinition(String code, String accountCode) {
        SpecialTaxDefinition def = new SpecialTaxDefinition();
        def.setCompanyId(COMPANY_ID);
        def.setCode(code);
        def.setName("Test " + code);
        def.setRatePercent(BigDecimal.ZERO);
        def.setFixedAmount(BigDecimal.ZERO);
        def.setAccountCode(accountCode);
        def.setIsActive(true);
        return specialTaxDefinitionRepository.save(def);
    }

    private void persistChartOfAccount(String code, String name) {
        if (chartOfAccountRepository.findByCompanyIdAndAccountCode(COMPANY_ID, code).isPresent()) {
            return;
        }
        ChartOfAccount acc = new ChartOfAccount();
        acc.setCompanyId(COMPANY_ID);
        acc.setAccountCode(code);
        acc.setAccountName(name);
        acc.setParentCode("360");
        acc.setAccountLevel(com.serp.domain.accounting.AccountLevel.ALT_HESAP);
        acc.setAccountType("PASIF");
        acc.setNormalBalance(com.serp.domain.accounting.PostingSide.CREDIT);
        acc.setIsActive(true);
        acc.setIsSelectable(true);
        chartOfAccountRepository.save(acc);
    }

    private JournalEntry postViaFullLifecycle(Long invoiceId, Long userId, PostingEventType event) {
        salesInvoiceService.approve(invoiceId, userId);
        salesInvoiceService.sendToGib(invoiceId, userId);
        salesInvoiceService.confirmEfatura(invoiceId, userId);
        return journalEntryRepository.findAll().stream()
                .filter(e -> invoiceId.equals(e.getSourceDocumentId()) && e.getSourceEvent() == event)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Yevmiye kaydi bulunamadı (source=" + invoiceId + ", event=" + event + ")"));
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

    /** bkz. sınıf yorumu - `SalesInvoiceController`'ın gerçek create() akışını (ürün/pricing
     * engine) atlayıp `InvoiceItem`'ı doğrudan ÖTV alanlarıyla kurar - bu testin odağı POSTING/
     * YÖNLENDİRME mantığı, kalem-inşa mantığı `SalesInvoiceController`'da zaten ayrı doğrulandı
     * (canlı API testiyle). */
    private void addSpecialTaxItem(Invoice invoice, String stockCode, BigDecimal unitPrice, String specialTaxCode, BigDecimal specialTaxAmount) {
        Product product = persistProduct(stockCode, unitPrice);
        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(unitPrice);
        item.setVatRate(new BigDecimal("20"));
        item.setSpecialTaxAmount(specialTaxAmount);
        item.setSpecialTaxCode(specialTaxCode);
        item.setLineTotal(unitPrice.add(specialTaxAmount).add(unitPrice.add(specialTaxAmount).multiply(new BigDecimal("0.20"))));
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
        warehouse.setWarehouseName("Ana Depo STAX Test " + System.nanoTime());
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
