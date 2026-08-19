package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.inventory.StockMovement;

/**
 * V1 (sema) + V2 (SS9.3 seed posting_rules) migration'larinin uygulandigi
 * gercek bir PostgreSQL'e karsi calisan uctan uca dogrulama: fatura onayi
 * -> stok hareketi + otomatik yevmiye kaydi (bkz. SS15 madde 3).
 *
 * <p>Calistirmak icin gercek bir PostgreSQL gerekir; SERP_DB_URL/USER/
 * PASSWORD ortam degiskenleriyle {@code application.yml} uzerinden
 * yapilandirilir (bkz. CLAUDE.md gelistirme notlari).
 */
@SpringBootTest
@Transactional
class SalesInvoiceApprovalIntegrationTest {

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

    @Test
    void creditInvoiceApprovalPostsBalancedJournalEntryAndDeductsStock() {
        User approver = persistUser("test.approver");
        Customer customer = persistCustomer("MUS-001");
        Product product = persistProduct("URN-001", new BigDecimal("50"));
        Warehouse warehouse = persistWarehouse();

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY_ID);
        invoice.setInvoiceNumber("FAT-TEST-001");
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setNetTotal(new BigDecimal("100.00"));
        invoice.setVatTotal(new BigDecimal("20.00"));
        invoice.setGrandTotal(new BigDecimal("120.00"));

        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("2"));
        item.setUnitPrice(new BigDecimal("50.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("120.00"));
        item.setInvoice(invoice);
        invoice.getItems().add(item);

        Invoice saved = invoiceRepository.save(invoice);

        salesInvoiceService.approve(saved.getId(), approver.getId());

        Invoice approved = invoiceRepository.findById(saved.getId()).orElseThrow();
        assertThat(approved.getStatus()).isEqualTo(DocumentStatus.APPROVED);

        List<StockMovement> movements = stockMovementRepository.findAll();
        assertThat(movements).anySatisfy(m -> {
            assertThat(m.getSourceDocumentId()).isEqualTo(saved.getId());
            assertThat(m.getQuantityOut()).isEqualByComparingTo("2");
        });

        Product reloaded = productRepository.findById(product.getId()).orElseThrow();
        assertThat(reloaded.getCurrentStock()).isEqualByComparingTo("8"); // 10 - 2

        List<JournalEntry> entries = journalEntryRepository.findAll();
        JournalEntry entry = entries.stream()
                .filter(e -> saved.getId().equals(e.getSourceDocumentId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Yevmiye kaydi bulunamadi"));

        List<JournalEntryLine> lines = entry.getLines();
        assertThat(lines).hasSize(3);
        assertThat(sumDebit(lines)).isEqualByComparingTo("120.00");
        assertThat(sumCredit(lines)).isEqualByComparingTo("120.00");
        assertThat(lines).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo("120.01");
            assertThat(l.getDebit()).isEqualByComparingTo("120.00");
        });
    }

    @Test
    void cashInvoiceApprovalResolvesDefaultCashAccountToken() {
        User approver = persistUser("test.approver2");
        Customer customer = persistCustomer("MUS-002");
        Product product = persistProduct("URN-002", new BigDecimal("25"));
        Warehouse warehouse = persistWarehouse();

        Invoice invoice = new Invoice();
        invoice.setCompanyId(COMPANY_ID);
        invoice.setInvoiceNumber("FAT-TEST-002");
        invoice.setCustomerId(customer.getId());
        invoice.setWarehouseId(warehouse.getId());
        invoice.setInvoiceDate(LocalDate.now());
        invoice.setPaymentType(PaymentType.CASH);
        invoice.setSource(DocumentSource.STANDARD);
        invoice.setNetTotal(new BigDecimal("50.00"));
        invoice.setVatTotal(new BigDecimal("10.00"));
        invoice.setGrandTotal(new BigDecimal("60.00"));

        InvoiceItem item = new InvoiceItem();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("2"));
        item.setUnitPrice(new BigDecimal("25.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("60.00"));
        item.setInvoice(invoice);
        invoice.getItems().add(item);

        Invoice saved = invoiceRepository.save(invoice);

        salesInvoiceService.approve(saved.getId(), approver.getId());

        JournalEntry entry = journalEntryRepository.findAll().stream()
                .filter(e -> saved.getId().equals(e.getSourceDocumentId()))
                .findFirst()
                .orElseThrow();

        assertThat(entry.getLines()).anySatisfy(l -> {
            // {DEFAULT_CASH_ACCOUNT} -> SALES_INV_DEFAULT_CASH_ACCOUNT_ID=1 -> cash_bank_accounts(1).account_code
            assertThat(l.getAccountCode()).isEqualTo("100.01");
            assertThat(l.getDebit()).isEqualByComparingTo("60.00");
        });
    }

    private BigDecimal sumDebit(List<JournalEntryLine> lines) {
        return lines.stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal sumCredit(List<JournalEntryLine> lines) {
        return lines.stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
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
        customer.setCompanyName("Test Musteri " + code);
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
