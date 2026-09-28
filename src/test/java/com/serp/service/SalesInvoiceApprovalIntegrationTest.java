package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.DocumentStatus;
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
import com.serp.repository.StockMovementRepository;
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

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.inventory.StockMovement;

/**
 * Gerçek bir PostgreSQL'e karşı çalışan uçtan uca doğrulama: Satış Faturası tam e-Fatura
 * yaşam döngüsü (onay → GİB'e gönder → GİB onayı) sonunda stok hareketi + DENGELİ otomatik
 * yevmiye kaydı üretilir (bkz. SS15 madde 3, GÖREV bölüm 7 - yevmiye onay anında DEĞİL GİB
 * onayında kesilir).
 *
 * <p>bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - yevmiye satırları kalemlerin KDV
 * oranına göre {@code 600.xx}/{@code 391.xx} alt hesaplarına bölünür (matris matrah/KDV).
 *
 * <p>Çalıştırmak için gerçek bir PostgreSQL gerekir; SERP_DB_URL/USER/PASSWORD ortam
 * değişkenleriyle {@code application.yml} üzerinden yapılandırılır. Entegratör HTTP çağrısı
 * {@link EInvoiceIntegratorClient} mock'lanır (harici mock sunucusuna bağımlılık YOK).
 */
@SpringBootTest
@Transactional
class SalesInvoiceApprovalIntegrationTest {
    @org.springframework.beans.factory.annotation.Autowired com.serp.repository.CashBankAccountRepository cashBankAccountRepository;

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
    private StockMovementRepository stockMovementRepository;

    @Autowired
    private UserRepository userRepository;

    @MockBean
    private EInvoiceIntegratorClient eInvoiceIntegratorClient;

    @Test
    void creditInvoiceLifecyclePostsBalancedJournalEntryAndDeductsStock() {
        mockIntegratorSuccess();
        User approver = persistUser("test.approver");
        Customer customer = persistCustomer("MUS-001");
        Product product = persistProduct("URN-001", new BigDecimal("50"));
        Warehouse warehouse = persistWarehouse();

        Invoice invoice = baseInvoice("FAT-TEST-001", customer, warehouse, PaymentType.CREDIT,
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"));
        addItem(invoice, product, "2", "50.00", "20");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId());

        Invoice approved = invoiceRepository.findById(saved.getId()).orElseThrow();
        assertThat(approved.getStatus()).isEqualTo(DocumentStatus.APPROVED);

        List<StockMovement> movements = stockMovementRepository.findAll();
        assertThat(movements).anySatisfy(m -> {
            assertThat(m.getSourceDocumentId()).isEqualTo(saved.getId());
            assertThat(m.getQuantityOut()).isEqualByComparingTo("2");
        });
        assertThat(productRepository.findById(product.getId()).orElseThrow().getCurrentStock())
                .isEqualByComparingTo("8"); // 10 - 2

        List<JournalEntryLine> lines = entry.getLines();
        assertThat(sumDebit(lines)).isEqualByComparingTo("120.00");
        assertThat(sumCredit(lines)).isEqualByComparingTo("120.00");
        assertLine(lines, "120.01", "120.00", null);
        // FINDING-26: %20 KDV → 600.20 / 391.20 (eskiden 600.01 / 391.01'e yazılıyordu).
        assertLine(lines, "600.20", null, "100.00");
        assertLine(lines, "391.20", null, "20.00");
        assertThat(lines).noneMatch(l -> "600.01".equals(l.getAccountCode()) || "391.01".equals(l.getAccountCode()));
    }

    @Test
    void cashInvoiceLifecycleResolvesDefaultCashAccountToken() {
        com.serp.support.CashDefaults.mark(cashBankAccountRepository, 1L, "SALES_STANDARD");
        mockIntegratorSuccess();
        User approver = persistUser("test.approver2");
        Customer customer = persistCustomer("MUS-002");
        Product product = persistProduct("URN-002", new BigDecimal("25"));
        Warehouse warehouse = persistWarehouse();

        Invoice invoice = baseInvoice("FAT-TEST-002", customer, warehouse, PaymentType.CASH,
                new BigDecimal("50.00"), new BigDecimal("10.00"), new BigDecimal("60.00"));
        addItem(invoice, product, "2", "25.00", "20");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId());

        assertThat(sumDebit(entry.getLines())).isEqualByComparingTo("60.00");
        assertThat(sumCredit(entry.getLines())).isEqualByComparingTo("60.00");
        // {DEFAULT_CASH_ACCOUNT} -> SALES_INV_DEFAULT_CASH_ACCOUNT_ID=1 -> cash_bank_accounts(1).account_code
        assertLine(entry.getLines(), "100.01", "60.00", null);
        assertLine(entry.getLines(), "600.20", null, "50.00");
        assertLine(entry.getLines(), "391.20", null, "10.00");
    }

    @Test
    void multiRateInvoiceSplitsJournalLinesByVatRate() {
        mockIntegratorSuccess();
        User approver = persistUser("test.approver3");
        Customer customer = persistCustomer("MUS-003");
        Product tenPct = persistProduct("URN-010", new BigDecimal("100"));
        Product twentyPct = persistProduct("URN-020", new BigDecimal("200"));
        Warehouse warehouse = persistWarehouse();

        // %10: 1 × 100 = 100 matrah + 10 KDV;  %20: 2 × 100 = 200 matrah + 40 KDV
        Invoice invoice = baseInvoice("FAT-TEST-003", customer, warehouse, PaymentType.CREDIT,
                new BigDecimal("300.00"), new BigDecimal("50.00"), new BigDecimal("350.00"));
        addItem(invoice, tenPct, "1", "100.00", "10");
        addItem(invoice, twentyPct, "2", "100.00", "20");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId());
        List<JournalEntryLine> lines = entry.getLines();

        assertThat(sumDebit(lines)).isEqualByComparingTo("350.00");
        assertThat(sumCredit(lines)).isEqualByComparingTo("350.00");
        assertLine(lines, "120.01", "350.00", null);
        assertLine(lines, "600.10", null, "100.00");
        assertLine(lines, "600.20", null, "200.00");
        assertLine(lines, "391.10", null, "10.00");
        assertLine(lines, "391.20", null, "40.00");
        // Tek bir "toplam" satırı KALMAMALI - matris kayıt.
        assertThat(lines).filteredOn(l -> l.getAccountCode().startsWith("600.")).hasSize(2);
        assertThat(lines).filteredOn(l -> l.getAccountCode().startsWith("391.")).hasSize(2);
    }

    // ---------------------------------------------------------------------------------------

    private JournalEntry postViaFullLifecycle(Long invoiceId, Long userId) {
        salesInvoiceService.approve(invoiceId, userId);
        salesInvoiceService.sendToGib(invoiceId, userId);
        salesInvoiceService.confirmEfatura(invoiceId, userId);
        // bkz. test.md BUG-0002 - artık faturaya bağlı BİRDEN FAZLA fiş var (SALES_INVOICE_APPROVED
        // + COGS_POSTED, ikincisi KDV oranına göre 153.xx'e bölünmüş); `findFirst` DB sırasına
        // bağlı kalmasın diye açıkça ANA GELİR fişi (SALES_INVOICE_APPROVED) seçilir.
        return journalEntryRepository.findAll().stream()
                .filter(e -> invoiceId.equals(e.getSourceDocumentId())
                        && e.getSourceEvent() == com.serp.domain.accounting.PostingEventType.SALES_INVOICE_APPROVED)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Yevmiye kaydi bulunamadı (source=" + invoiceId + ")"));
    }

    private void mockIntegratorSuccess() {
        when(eInvoiceIntegratorClient.send(anyLong(), any(), any(), any()))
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

    private BigDecimal sumDebit(List<JournalEntryLine> lines) {
        return lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal sumCredit(List<JournalEntryLine> lines) {
        return lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Invoice baseInvoice(
            String number, Customer customer, Warehouse warehouse, PaymentType paymentType,
            BigDecimal net, BigDecimal vat, BigDecimal grand) {
        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY_ID);
        invoice.setInvoiceNumber(number);
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(paymentType);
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
        product.setStockCode(code);
        product.setProductName("Test Urun " + code);
        product.setUnit("ADET");
        product.setSalesPrice(price);
        product.setCurrentStock(new BigDecimal("10"));
        return productRepository.save(product);
    }

    private Warehouse persistWarehouse() {
        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY_ID);
        warehouse.setWarehouseName("Ana Depo Test");
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
