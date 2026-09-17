package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

import com.serp.domain.accounting.AccountLevel;
import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.accounting.ProductAccountMapping;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.StockMovementType;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CategoryRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductAccountMappingRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.web.dto.ProductAccountMappingDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" (Ürün/Ürün Kategorisi × 600/621/153 Hesap
 * Yönlendirmesi) uçtan uca doğrulama. {@link PartyAccountOverridePostingIntegrationTest}/{@link
 * Madde133CostEngineTest} İLE AYNI desen - gerçek PostgreSQL'e karşı, tam Satış/Alış Faturası
 * yaşam döngüsü. Eşleştirme tanımlanmamış ürünlerin davranışı DEĞİŞMEDİĞİNİ (KDV oranı formülüne
 * düşüş) VE eşleştirmeli ürünlerin override hesabına düştüğünü doğrular.
 */
@SpringBootTest
@Transactional
class ProductAccountMappingPostingIntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesInvoiceService salesInvoiceService;
    @Autowired PurchaseInvoiceService purchaseInvoiceService;
    @Autowired ProductAccountMappingService productAccountMappingService;
    @Autowired ProductAccountMappingRepository productAccountMappingRepository;
    @Autowired ChartOfAccountRepository chartOfAccountRepository;
    @Autowired StockMovementService stockMovementService;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired ProductRepository productRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired UserRepository userRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired PurchaseInvoiceRepository purchaseInvoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    @MockBean EInvoiceIntegratorClient eInvoiceIntegratorClient;

    private long seq = System.nanoTime() % 100000;

    @Test
    void unmappedProduct_stillPostsToDefaultVatRateAccounts() {
        mockGibSuccess();
        Product product = persistProduct(null);
        // bkz. sınıf yorumu - BİLİNÇLİ olarak HİÇBİR ProductAccountMapping oluşturulmadı.
        Invoice saved = persistDraftInvoice(product, "100.00", "20.00", "120.00", "1", "100.00", "20");

        JournalEntry entry = approveSalesFullLifecycle(saved.getId());

        assertLine(entry.getLines(), "600.20", null, "100.00");
        assertThat(entry.getLines()).noneMatch(l -> "600.05".equals(l.getAccountCode()));
    }

    @Test
    void mixedInvoice_oneProductOverridden_othersFallToVatRateFormula() {
        mockGibSuccess();
        Product overridden = persistProduct(null);
        Product plain = persistProduct(null);
        mapProduct(ProductAccountMappingDimensionType.URUN, overridden.getId(), "600", "600.05");

        Invoice invoice = baseInvoice("MIX-" + (seq++), persistCustomer(), persistWarehouse(),
                new BigDecimal("300.00"), new BigDecimal("60.00"), new BigDecimal("360.00"));
        addSalesItem(invoice, overridden, "1", "100.00", "20");
        addSalesItem(invoice, plain, "1", "200.00", "20");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = approveSalesFullLifecycle(saved.getId());

        assertLine(entry.getLines(), "600.05", null, "100.00");
        assertLine(entry.getLines(), "600.20", null, "200.00");
    }

    @Test
    void categoryOverride_usedWhenNoProductSpecificMapping() {
        mockGibSuccess();
        Category category = persistCategory();
        Product product = persistProduct(category.getId());
        mapProduct(ProductAccountMappingDimensionType.URUN_KATEGORISI, category.getId(), "600", "600.05");

        Invoice saved = persistDraftInvoice(product, "150.00", "30.00", "180.00", "1", "150.00", "20");

        JournalEntry entry = approveSalesFullLifecycle(saved.getId());

        assertLine(entry.getLines(), "600.05", null, "150.00");
        assertThat(entry.getLines()).noneMatch(l -> "600.20".equals(l.getAccountCode()));
    }

    /** bkz. plan Bölüm 6 - "EN KRİTİK doğrulama": 621/153 override'lı bir ürünün COGS_POSTED
     * fişi override hesaplarına düşmeli VE fatura iptalinde COGS_CANCELLED bunun BİREBİR
     * tersini (aynı hesaplar, ters taraf) atmalı - reversal simetrisi bozulmamalı. */
    @Test
    void cogsPostedAndCancelled_withProductOverride_reversalStaysSymmetric() {
        mockGibSuccess();
        setValuationMethod("WEIGHTED_AVERAGE");
        // bkz. Madde133CostEngineTest#product() İLE AYNI ilke - stockMovementService.recordIn'in
        // hareketli ortalama hesabı `qtyBefore`yi Product.currentStock'tan okur; persistProduct()
        // diğer testler için o alanı 50 ile başlatıyor (bedava/maliyetsiz stok gibi hesaba
        // karışıp ortalamayı seyreltmesin diye) burada BİLİNÇLİ olarak SIFIR ile başlatılır.
        Product product = new Product();
        product.setCompanyId(COMPANY);
        product.setStockCode("PAM-COGS-" + (seq++));
        product.setProductName("PAM COGS Test Urun");
        product.setUnit("ADET");
        product.setCurrentStock(BigDecimal.ZERO);
        product = productRepository.save(product);
        stockMovementService.recordIn(COMPANY, product.getId(), null, StockMovementType.ACILIS, 1L,
                new BigDecimal("100"), new BigDecimal("40"));
        persistChartOfAccount("621.99", "Test STMM Override");
        persistChartOfAccount("153.99", "Test Stok Override");
        mapProduct(ProductAccountMappingDimensionType.URUN, product.getId(), "621", "621.99");
        mapProduct(ProductAccountMappingDimensionType.URUN, product.getId(), "153", "153.99");

        Invoice saved = persistDraftInvoice(product, "1000.00", "200.00", "1200.00", "10", "100.00", "20");
        approveSalesFullLifecycle(saved.getId());

        JournalEntry cogs = journalEntryFor(saved.getId(), PostingEventType.COGS_POSTED);
        assertThat(cogs.getLines()).anyMatch(l -> "621.99".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("400.00")) == 0);
        assertThat(cogs.getLines()).anyMatch(l -> "153.99".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("400.00")) == 0);
        assertThat(cogs.getLines()).noneMatch(l -> "621.01".equals(l.getAccountCode()) || "153.20".equals(l.getAccountCode()));

        salesInvoiceService.cancelApproved(saved.getId(), 1L);

        JournalEntry cogsCancel = journalEntryFor(saved.getId(), PostingEventType.COGS_CANCELLED);
        assertThat(cogsCancel.getLines()).anyMatch(l -> "621.99".equals(l.getAccountCode()) && l.getCredit().compareTo(new BigDecimal("400.00")) == 0);
        assertThat(cogsCancel.getLines()).anyMatch(l -> "153.99".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("400.00")) == 0);
    }

    @Test
    void purchaseInvoiceApproved_withProductOverride_stockInUsesOverrideAccount() {
        mockGibSuccess();
        Product product = persistProduct(null);
        persistChartOfAccount("153.98", "Test Alış Stok Override");
        mapProduct(ProductAccountMappingDimensionType.URUN, product.getId(), "153", "153.98");

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(COMPANY);
        invoice.setSupplierId(persistSupplier().getId());
        invoice.setWarehouseId(persistWarehouse().getId());
        invoice.setInvoiceNumber("PAM-PI-" + (seq++));
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setCreatedAt(java.time.LocalDateTime.now());
        invoice.setCurrency("TRY");
        invoice.setStatus(DocumentStatus.DRAFT);
        invoice.setNetTotal(new BigDecimal("500.00"));
        invoice.setVatTotal(new BigDecimal("100.00"));
        invoice.setGrandTotal(new BigDecimal("600.00"));

        PurchaseInvoiceItem item = new PurchaseInvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("5"));
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("600.00"));
        item.setPurchaseInvoice(invoice);
        invoice.getItems().add(item);
        Long invoiceId = purchaseInvoiceRepository.save(invoice).getId();

        purchaseInvoiceService.approve(invoiceId, 1L);
        purchaseInvoiceService.sendToGib(invoiceId, 1L);
        purchaseInvoiceService.confirmEfatura(invoiceId, 1L, null);

        JournalEntry entry = journalEntryFor(invoiceId, PostingEventType.PURCHASE_INVOICE_APPROVED);
        assertThat(entry.getLines()).anyMatch(l -> "153.98".equals(l.getAccountCode()) && l.getDebit().compareTo(new BigDecimal("500.00")) == 0);
        assertThat(entry.getLines()).noneMatch(l -> "153.20".equals(l.getAccountCode()));
    }

    @Test
    void invalidTargetAccountCode_fallsBackSafelyToVatRateFormula() {
        mockGibSuccess();
        Product product = persistProduct(null);
        // bkz. ProductAccountMappingService.create() KAYIT ANINDA hedef kodu doğrular - geçersiz
        // bir kodu simüle etmek için burada BİLİNÇLİ olarak servis atlanır, repository'ye
        // doğrudan yazılır (gerçek hayatta hesap SONRADAN silinmiş bir eşleştirmeyi simüle eder).
        ProductAccountMapping invalid = new ProductAccountMapping();
        invalid.setCompanyId(COMPANY);
        invalid.setDimensionType(ProductAccountMappingDimensionType.URUN);
        invalid.setDimensionValueId(product.getId());
        invalid.setBaseCode("600");
        invalid.setTargetAccountCode("999.99");
        invalid.setIsActive(true);
        productAccountMappingRepository.save(invalid);

        Invoice saved = persistDraftInvoice(product, "100.00", "20.00", "120.00", "1", "100.00", "20");

        JournalEntry entry = approveSalesFullLifecycle(saved.getId());

        assertLine(entry.getLines(), "600.20", null, "100.00");
        assertThat(entry.getLines()).noneMatch(l -> "999.99".equals(l.getAccountCode()));
    }

    // ---------------------------------------------------------------------------------------

    private JournalEntry approveSalesFullLifecycle(Long invoiceId) {
        salesInvoiceService.approve(invoiceId, 1L);
        salesInvoiceService.sendToGib(invoiceId, 1L);
        salesInvoiceService.confirmEfatura(invoiceId, 1L);
        return journalEntryFor(invoiceId, PostingEventType.SALES_INVOICE_APPROVED);
    }

    private JournalEntry journalEntryFor(Long sourceDocumentId, PostingEventType eventType) {
        return journalEntryRepository.findAll().stream()
                .filter(e -> sourceDocumentId.equals(e.getSourceDocumentId()) && e.getSourceEvent() == eventType)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Yevmiye kaydi bulunamadi: source=" + sourceDocumentId + " event=" + eventType));
    }

    private void mockGibSuccess() {
        lenient().when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
                .thenReturn(new EInvoiceIntegratorClient.IntegratorSendResult(true, 200, "<ok/>", null));
    }

    private void setValuationMethod(String v) {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, "INV_VALUATION_METHOD").ifPresent(sp -> {
            sp.setParamValue(v);
            systemParameterRepository.save(sp);
        });
    }

    private void mapProduct(ProductAccountMappingDimensionType dimensionType, Long dimensionValueId, String baseCode, String targetAccountCode) {
        ProductAccountMappingDto dto = new ProductAccountMappingDto();
        dto.setDimensionType(dimensionType);
        dto.setDimensionValueId(dimensionValueId);
        dto.setBaseCode(baseCode);
        dto.setTargetAccountCode(targetAccountCode);
        dto.setIsActive(true);
        productAccountMappingService.create(COMPANY, dto);
    }

    private void persistChartOfAccount(String code, String name) {
        ChartOfAccount a = new ChartOfAccount();
        a.setCompanyId(COMPANY);
        a.setAccountCode(code);
        a.setAccountName(name);
        a.setAccountLevel(AccountLevel.ALT_HESAP);
        a.setIsSelectable(true);
        chartOfAccountRepository.save(a);
    }

    private Invoice persistDraftInvoice(Product product, String net, String vat, String grand, String qty, String unitPrice, String vatRate) {
        Invoice invoice = baseInvoice("PAM-" + (seq++), persistCustomer(), persistWarehouse(),
                new BigDecimal(net), new BigDecimal(vat), new BigDecimal(grand));
        addSalesItem(invoice, product, qty, unitPrice, vatRate);
        return invoiceRepository.save(invoice);
    }

    private Invoice baseInvoice(String number, Customer customer, Warehouse warehouse, BigDecimal net, BigDecimal vat, BigDecimal grand) {
        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY);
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

    private void addSalesItem(Invoice invoice, Product product, String qty, String unitPrice, String vatRate) {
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

    private Product persistProduct(Long categoryId) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("PAM-" + (seq++));
        p.setProductName("PAM Test Urun " + seq);
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("50"));
        p.setCategoryId(categoryId);
        return productRepository.save(p);
    }

    private Category persistCategory() {
        Category c = new Category();
        c.setCompanyId(COMPANY);
        c.setName("PAM Test Kategori " + (seq++));
        return categoryRepository.save(c);
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("PAM-" + (seq++));
        c.setCompanyName("PAM Test Musteri " + seq);
        return customerRepository.save(c);
    }

    private Supplier persistSupplier() {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("PAM-SUP-" + (seq++));
        s.setCompanyName("PAM Test Tedarikci");
        return supplierRepository.save(s);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("PAM Test Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(w);
    }
}
