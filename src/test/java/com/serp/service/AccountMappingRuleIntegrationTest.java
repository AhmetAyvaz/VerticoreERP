package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.serp.domain.accounting.AccountMappingDimensionType;
import com.serp.domain.accounting.AccountMappingRule;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.common.DocumentSource;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.AccountMappingRuleRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.einvoice.EInvoiceIntegratorClient;
import com.serp.web.CustomerController;
import com.serp.web.SupplierController;
import com.serp.web.dto.CustomerDto;
import com.serp.web.dto.SupplierDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu) - uçtan uca doğrulama.
 * {@link SalesInvoiceApprovalIntegrationTest} ile AYNI kurulum deseni (gerçek PostgreSQL,
 * e-Fatura entegratörü mock'lanır, tam yaşam döngüsü onay→GİB gönder→GİB onayı üzerinden
 * yevmiye kaydı üretilir - onay anında DEĞİL).
 */
@SpringBootTest
@Transactional
class AccountMappingRuleIntegrationTest {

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
    private AccountMappingRuleRepository accountMappingRuleRepository;

    @Autowired
    private AccountMappingRuleService accountMappingRuleService;

    @Autowired
    private SupplierRepository supplierRepository;

    @Autowired
    private CustomerController customerController;

    @Autowired
    private SupplierController supplierController;

    @Autowired
    private com.serp.repository.MasterDataItemRepository masterDataItemRepository;

    /** bkz. V228 - "Kadikoy Vergi Dairesi" seed satırı kullanımda değilse pasife alınır; bu test
     * dosyası müşteri/tedarikçi fixture'ında bu ismi sabit kullandığından (MASTER:TAX_OFFICE
     * doğrulaması yalnızca AKTİF satırları kabul eder) kendi aktif satırını garanti eder - üretimin
     * gerçek seed'ine bağımlı kalmaz (Madde134/135'teki kasa/banka fixture düzeltmesiyle AYNI ilke). */
    @BeforeEach
    void ensureTaxOfficeActive() {
        var item = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndNameIgnoreCase(COMPANY_ID, "TAX_OFFICE", "Kadikoy Vergi Dairesi")
                .orElseGet(() -> {
                    var m = new com.serp.domain.parameter.MasterDataItem();
                    m.setCompanyId(COMPANY_ID);
                    m.setCategory("TAX_OFFICE");
                    m.setName("Kadikoy Vergi Dairesi");
                    return m;
                });
        item.setIsActive(true);
        masterDataItemRepository.save(item);
    }

    @MockBean
    private EInvoiceIntegratorClient eInvoiceIntegratorClient;

    @Test
    void customerWithMappingPostsToOverrideAccountInsteadOfDefault() {
        mockIntegratorSuccess();
        User approver = persistUser("amr.approver1");
        Customer customer = persistCustomer("AMR-001");
        // bkz. sınıf yorumu - "120.02" (Yurtdışı Alıcılar) şirket 1'in hesap planında ZATEN
        // tanımlı gerçek bir hesap (ihracat müşterisi kontrol hesabı) - yeni bir hesap
        // OLUŞTURMAYA gerek yok, gerçekçi bir örnek: bu müşteri ihracat müşterisi olsun.
        AccountMappingRuleDtoLike request = new AccountMappingRuleDtoLike();
        request.partyType = PartyType.CUSTOMER;
        request.dimensionType = AccountMappingDimensionType.CARI;
        request.dimensionValueId = customer.getId();
        request.targetAccountCode = "120.02";
        createMapping(request);

        Product product = persistProduct("AMR-URN-001", new BigDecimal("50"));
        Warehouse warehouse = persistWarehouse();
        Invoice invoice = baseInvoice("AMR-FAT-001", customer, warehouse,
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("120.00"));
        addItem(invoice, product, "2", "50.00", "20");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId());
        List<JournalEntryLine> lines = entry.getLines();

        assertLine(lines, "120.02", "120.00", null);
        assertThat(lines).noneMatch(l -> "120.01".equals(l.getAccountCode()));
    }

    @Test
    void customerWithoutMappingStillPostsToDefaultAccount() {
        mockIntegratorSuccess();
        User approver = persistUser("amr.approver2");
        Customer customer = persistCustomer("AMR-002");
        // Bilinçli olarak HİÇBİR AccountMappingRule oluşturulmadı.
        Product product = persistProduct("AMR-URN-002", new BigDecimal("30"));
        Warehouse warehouse = persistWarehouse();
        Invoice invoice = baseInvoice("AMR-FAT-002", customer, warehouse,
                new BigDecimal("30.00"), new BigDecimal("6.00"), new BigDecimal("36.00"));
        addItem(invoice, product, "1", "30.00", "20");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId());

        assertLine(entry.getLines(), "120.01", "36.00", null);
    }

    @Test
    void mappingToNonExistentAccountFallsBackToDefaultWithoutBreakingPosting() {
        mockIntegratorSuccess();
        User approver = persistUser("amr.approver3");
        Customer customer = persistCustomer("AMR-003");
        // bkz. sınıf yorumu - servis katmanını (kayıt anında hesap planı doğrulaması yapar)
        // BİLİNÇLİ OLARAK atlayıp repository'ye doğrudan yazıyoruz: "eşleştirme tanımlandıktan
        // SONRA hedef hesap hesap planından silinirse ne olur" savunmacı senaryosunu test eder.
        AccountMappingRule rule = new AccountMappingRule();
        rule.setCompanyId(COMPANY_ID);
        rule.setPartyType(PartyType.CUSTOMER);
        rule.setDimensionType(AccountMappingDimensionType.CARI);
        rule.setDimensionValueId(customer.getId());
        rule.setTargetAccountCode("120.99");
        rule.setIsActive(true);
        accountMappingRuleRepository.save(rule);

        Product product = persistProduct("AMR-URN-003", new BigDecimal("40"));
        Warehouse warehouse = persistWarehouse();
        Invoice invoice = baseInvoice("AMR-FAT-003", customer, warehouse,
                new BigDecimal("40.00"), new BigDecimal("8.00"), new BigDecimal("48.00"));
        addItem(invoice, product, "1", "40.00", "20");
        Invoice saved = invoiceRepository.save(invoice);

        JournalEntry entry = postViaFullLifecycle(saved.getId(), approver.getId());

        assertLine(entry.getLines(), "120.01", "48.00", null);
        assertThat(entry.getLines()).noneMatch(l -> "120.99".equals(l.getAccountCode()));
    }

    // --- Faz 2 - "Muhasebe Hesap Kodu" musteri/tedarikci formunda ZORUNLU -------------------

    @Test
    void customerCreateWithoutAccountCodeThrowsBusinessRuleViolation() {
        authenticateAsCompany1();
        CustomerDto request = validCustomerRequest("AMR Zorunlu Test AS");
        request.setAccountCode(null);
        assertThatThrownBy(() -> customerController.create(request))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void supplierCreateWithoutAccountCodeThrowsBusinessRuleViolation() {
        authenticateAsCompany1();
        SupplierDto request = validSupplierRequest("AMR Zorunlu Tedarikci AS");
        request.setAccountCode(null);
        assertThatThrownBy(() -> supplierController.create(request))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void customerCreateWithAccountCodeWritesCariMapping() {
        authenticateAsCompany1();
        CustomerDto request = validCustomerRequest("AMR Hesap Kodlu Musteri AS");
        CustomerDto created = customerController.create(request);

        AccountMappingRule rule = accountMappingRuleRepository
                .findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
                        COMPANY_ID, PartyType.CUSTOMER, AccountMappingDimensionType.CARI, created.getId())
                .orElseThrow(() -> new AssertionError("CARI eşleştirmesi oluşmadı"));
        assertThat(rule.getTargetAccountCode()).isEqualTo("120.01");
        assertThat(rule.getIsActive()).isTrue();
        assertThat(created.getAccountCode()).isEqualTo("120.01");
    }

    @Test
    void customerUpdateWithDifferentAccountCodeUpdatesExistingRowNotDuplicate() {
        authenticateAsCompany1();
        CustomerDto request = validCustomerRequest("AMR Guncelleme Test AS");
        CustomerDto created = customerController.create(request);

        created.setAccountCode("120.02");
        customerController.update(created.getId(), created);

        List<AccountMappingRule> rows = accountMappingRuleRepository.findByCompanyIdAndPartyTypeAndDimensionType(
                COMPANY_ID, PartyType.CUSTOMER, AccountMappingDimensionType.CARI);
        long matchingRows = rows.stream().filter(r -> created.getId().equals(r.getDimensionValueId())).count();
        assertThat(matchingRows).isEqualTo(1);
        AccountMappingRule rule = accountMappingRuleRepository
                .findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
                        COMPANY_ID, PartyType.CUSTOMER, AccountMappingDimensionType.CARI, created.getId())
                .orElseThrow();
        assertThat(rule.getTargetAccountCode()).isEqualTo("120.02");
    }

    @Test
    void customerUpdateReactivatesPreviouslyDeactivatedMapping() {
        authenticateAsCompany1();
        CustomerDto request = validCustomerRequest("AMR Reaktivasyon Test AS");
        CustomerDto created = customerController.create(request);

        AccountMappingRule rule = accountMappingRuleRepository
                .findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
                        COMPANY_ID, PartyType.CUSTOMER, AccountMappingDimensionType.CARI, created.getId())
                .orElseThrow();
        accountMappingRuleService.setStatus(COMPANY_ID, rule.getId(), false);

        created.setAccountCode("120.02");
        customerController.update(created.getId(), created);

        AccountMappingRule reactivated = accountMappingRuleRepository
                .findByCompanyIdAndPartyTypeAndDimensionTypeAndDimensionValueId(
                        COMPANY_ID, PartyType.CUSTOMER, AccountMappingDimensionType.CARI, created.getId())
                .orElseThrow();
        assertThat(reactivated.getIsActive()).isTrue();
        assertThat(reactivated.getTargetAccountCode()).isEqualTo("120.02");
    }

    /** bkz. TcknValidator.isValidVkn - CustomerController/SupplierController.create() GERÇEK
     * MOD97-benzeri VKN sağlama hanesi kontrolü yaptığından ("1111111111" yalnızca UNIQUE'lik
     * kontrolünde EXEMPT, checksum'da DEĞİL), buradaki iki değer algoritmaya göre GEÇERLİ birer
     * VKN - gerçek verilerle çakışma ihtimali yok denecek kadar düşük. */
    private CustomerDto validCustomerRequest(String companyName) {
        CustomerDto dto = new CustomerDto();
        dto.setCompanyName(companyName);
        dto.setTaxNumber("9876543217");
        dto.setTaxOffice("Kadikoy Vergi Dairesi");
        dto.setRiskLimit(new BigDecimal("10000"));
        dto.setAccountCode("120.01");
        return dto;
    }

    private SupplierDto validSupplierRequest(String companyName) {
        SupplierDto dto = new SupplierDto();
        dto.setCompanyName(companyName);
        dto.setTaxNumber("1928374655");
        dto.setTaxOffice("Kadikoy Vergi Dairesi");
        dto.setAccountCode("320.01");
        return dto;
    }

    private void authenticateAsCompany1() {
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        new com.serp.security.AuthenticatedPrincipal(
                                1L, COMPANY_ID, "amr.test.user", UserRole.ADMIN, 0L),
                        "x", List.of()));
    }

    // ---------------------------------------------------------------------------------------

    private void createMapping(AccountMappingRuleDtoLike req) {
        com.serp.web.dto.AccountMappingRuleDto dto = new com.serp.web.dto.AccountMappingRuleDto();
        dto.setPartyType(req.partyType);
        dto.setDimensionType(req.dimensionType);
        dto.setDimensionValueId(req.dimensionValueId);
        dto.setTargetAccountCode(req.targetAccountCode);
        dto.setIsActive(true);
        accountMappingRuleService.create(COMPANY_ID, dto);
    }

    /** Küçük bir DTO-benzeri yardımcı - test okunabilirliği için (gerçek DTO'yu kullanır). */
    private static class AccountMappingRuleDtoLike {
        PartyType partyType;
        AccountMappingDimensionType dimensionType;
        Long dimensionValueId;
        String targetAccountCode;
    }

    private JournalEntry postViaFullLifecycle(Long invoiceId, Long userId) {
        salesInvoiceService.approve(invoiceId, userId);
        salesInvoiceService.sendToGib(invoiceId, userId);
        salesInvoiceService.confirmEfatura(invoiceId, userId);
        return journalEntryRepository.findAll().stream()
                .filter(e -> invoiceId.equals(e.getSourceDocumentId())
                        && e.getSourceEvent() == com.serp.domain.accounting.PostingEventType.SALES_INVOICE_APPROVED)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Yevmiye kaydi bulunamadi (source=" + invoiceId + ")"));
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
        warehouse.setWarehouseName("Ana Depo AMR Test");
        warehouse.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.save(warehouse);
    }
}
