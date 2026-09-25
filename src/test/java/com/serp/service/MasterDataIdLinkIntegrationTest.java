package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.common.PartyType;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.parameter.MasterDataItem;
import com.serp.domain.purchase.Supplier;
import com.serp.domain.sales.Customer;
import com.serp.domain.user.UserRole;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.MasterDataItemRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.CustomerController;
import com.serp.web.PaymentController;
import com.serp.web.SalesInvoiceController;
import com.serp.web.SupplierController;
import com.serp.web.dto.CustomerDto;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.InvoiceItemDto;
import com.serp.web.dto.PaymentDto;
import com.serp.web.dto.SupplierDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Muhasebe Hesap Tanımları araştırması (docs/muhasebe-hesap-tanimlari-tasarim.md) - kullanıcı
 * kararı: master_data_items'a bağlı alanlar (Vergi Dairesi, Ödeme Yöntemi, Fatura Tipi) artık düz
 * metin/kod DEĞİL, gerçek veritabanı id'siyle bağlanır (Birim Tanımlama'daki unit_id ile AYNI ilke,
 * bkz. {@link com.serp.service.MasterDataLinkResolver}). Metin/kod kolonu (ör. {@code tax_office})
 * KALIR - istekte yalnızca kod/ad gönderen eski istemciler de aynen çalışır (best-effort id
 * çözümlenir, eşleşme yoksa id boş kalır ama metin bozulmaz).
 */
@SpringBootTest
@Transactional
class MasterDataIdLinkIntegrationTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired CustomerController customerController;
    @Autowired SupplierController supplierController;
    @Autowired PaymentController paymentController;
    @Autowired SalesInvoiceController salesInvoiceController;
    @Autowired com.serp.web.CashBankAccountController cashBankAccountController;
    @Autowired com.serp.web.ProductController productController;
    @Autowired MasterDataItemRepository masterDataItemRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired CashBankAccountRepository cashBankAccountRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired ProductRepository productRepository;

    private long seq = System.nanoTime() % 100000;

    @BeforeEach
    void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "mdlink.test.user", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private MasterDataItem activeTaxOffice(String name) {
        var item = masterDataItemRepository.findFirstByCompanyIdAndCategoryAndNameIgnoreCase(COMPANY, "TAX_OFFICE", name)
                .orElseGet(() -> {
                    var m = new MasterDataItem();
                    m.setCompanyId(COMPANY);
                    m.setCategory("TAX_OFFICE");
                    m.setName(name);
                    return m;
                });
        item.setIsActive(true);
        return masterDataItemRepository.save(item);
    }

    @Test
    void customerCreate_withTaxOfficeName_resolvesAndStoresId() {
        MasterDataItem office = activeTaxOffice("MDLINK Vergi Dairesi " + (seq++));
        CustomerDto request = new CustomerDto();
        request.setCompanyName("MDLINK Müşteri " + seq);
        request.setTaxNumber(validVkn());
        request.setTaxOffice(office.getName());
        request.setAccountCode("120.01");

        CustomerDto created = customerController.create(request);

        assertThat(created.getTaxOfficeId()).isEqualTo(office.getId());
        assertThat(created.getTaxOffice()).isEqualTo(office.getName());
        Customer saved = customerRepository.findById(created.getId()).orElseThrow();
        assertThat(saved.getTaxOfficeId()).isEqualTo(office.getId());
    }

    @Test
    void customerCreate_withTaxOfficeId_derivesNameAndStoresBoth() {
        MasterDataItem office = activeTaxOffice("MDLINK Vergi Dairesi ID " + (seq++));
        CustomerDto request = new CustomerDto();
        request.setCompanyName("MDLINK Müşteri ID " + seq);
        request.setTaxNumber(validVkn());
        request.setTaxOfficeId(office.getId());
        request.setAccountCode("120.01");

        CustomerDto created = customerController.create(request);

        assertThat(created.getTaxOffice()).isEqualTo(office.getName());
        assertThat(created.getTaxOfficeId()).isEqualTo(office.getId());
    }

    /** bkz. FieldDefinitionValidationService - `tax_office` alanı MASTER:TAX_OFFICE (katalogla
     * eşleşmeyen serbest metin zaten Customer/Supplier API'sinden geçemez, "geçerli bir seçenek
     * olmalıdır" ile reddedilir). Bu yüzden resolver'ın "eşleşme yoksa id boş kalır" dalı gerçek
     * hedef kitlesiyle (V229'un geri doldurmadığı ESKİ/tarihsel kayıtlar) doğrulanır, HTTP
     * katmanından değil - doğrudan çözümleyici üzerinden. */
    @Test
    void resolver_unknownText_returnsNull_legacyDataStaysUnlinkedNotBroken() {
        var result = masterDataLinkResolver.resolve(COMPANY, "TAX_OFFICE", null, "Hic Boyle Bir Vergi Dairesi Yok " + seq);
        assertThat(result).isNull();
    }

    @Autowired com.serp.service.MasterDataLinkResolver masterDataLinkResolver;

    /** bkz. V230 - Para Birimi id-baglantisi (Vergi Dairesi/Odeme Yontemi/Fatura Tipi ile
     * AYNI ilke). USD, master_data_items'ta company=1 icin varsayilan olarak AKTIF gelen
     * (seed) bir para birimi (bkz. IsoCurrencyCodes/MASTER:CURRENCY). */
    @Test
    void customerCreate_withCurrencyCode_resolvesAndStoresId() {
        MasterDataItem usd = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "CURRENCY", "USD").orElseThrow();
        CustomerDto request = new CustomerDto();
        request.setCompanyName("MDLINK Müşteri DVZ " + seq);
        request.setTaxNumber(validVkn());
        request.setTaxOffice(activeTaxOffice("MDLINK Vergi Dairesi DVZ " + (seq++)).getName());
        request.setCurrency("USD");
        request.setAccountCode("120.01");

        CustomerDto created = customerController.create(request);

        assertThat(created.getCurrencyId()).isEqualTo(usd.getId());
        assertThat(created.getCurrency()).isEqualTo("USD");
        Customer saved = customerRepository.findById(created.getId()).orElseThrow();
        assertThat(saved.getCurrencyId()).isEqualTo(usd.getId());
    }

    /** bkz. yukaridaki test yorumu - id-only istek de FieldDefinitionValidationService'in
     * MASTER:CURRENCY dogrulamasindan (validateCreate ONCESI resolveCurrencyTextFromId ile)
     * gecebilmeli, Vergi Dairesi'nde bulunan ayni yapisal sorunun AYNI cozumu. */
    @Test
    void customerCreate_withCurrencyId_derivesCodeAndStoresBoth() {
        MasterDataItem eur = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "CURRENCY", "EUR").orElseThrow();
        CustomerDto request = new CustomerDto();
        request.setCompanyName("MDLINK Müşteri DVZ ID " + seq);
        request.setTaxNumber(validVkn());
        request.setTaxOffice(activeTaxOffice("MDLINK Vergi Dairesi DVZ ID " + (seq++)).getName());
        request.setCurrencyId(eur.getId());
        request.setAccountCode("120.01");

        CustomerDto created = customerController.create(request);

        assertThat(created.getCurrency()).isEqualTo("EUR");
        assertThat(created.getCurrencyId()).isEqualTo(eur.getId());
    }

    @Test
    void cashBankAccountCreate_withCurrencyId_derivesCodeAndStoresBoth() {
        MasterDataItem usd = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "CURRENCY", "USD").orElseThrow();
        var request = new com.serp.web.dto.CashBankAccountDto();
        request.setAccountName("MDLINK Test Kasa DVZ " + (seq++));
        request.setAccountType("KASA");
        request.setCurrencyId(usd.getId());
        request.setAccountCode("100.01");

        var created = cashBankAccountController.create(request);

        assertThat(created.getCurrency()).isEqualTo("USD");
        assertThat(created.getCurrencyId()).isEqualTo(usd.getId());
    }

    @Test
    void productCreate_withCurrencyId_derivesCodeAndStoresBoth() {
        MasterDataItem usd = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "CURRENCY", "USD").orElseThrow();
        var request = new com.serp.web.dto.ProductDto();
        request.setProductName("MDLINK Test Ürün DVZ " + (seq++));
        request.setUnit("BR-0001");
        request.setSalesPrice(new BigDecimal("100"));
        request.setPurchasePrice(new BigDecimal("60"));
        request.setSalesVatRate(new BigDecimal("20"));
        request.setPurchaseVatRate(new BigDecimal("20"));
        request.setCurrencyId(usd.getId());

        var created = productController.create(request);

        assertThat(created.getCurrency()).isEqualTo("USD");
        assertThat(created.getCurrencyId()).isEqualTo(usd.getId());
    }

    @Test
    void supplierCreate_withTaxOfficeName_resolvesAndStoresId() {
        MasterDataItem office = activeTaxOffice("MDLINK Tedarikçi Vergi Dairesi " + (seq++));
        SupplierDto request = new SupplierDto();
        request.setCompanyName("MDLINK Tedarikçi " + seq);
        request.setTaxNumber(validVkn());
        request.setTaxOffice(office.getName());
        request.setAccountCode("320.01");

        SupplierDto created = supplierController.create(request);

        assertThat(created.getTaxOfficeId()).isEqualTo(office.getId());
        Supplier saved = supplierRepository.findById(created.getId()).orElseThrow();
        assertThat(saved.getTaxOfficeId()).isEqualTo(office.getId());
    }

    @Test
    void paymentCreate_withPaymentMethodCode_resolvesSystemRowId() {
        Customer customer = persistCustomer();
        CashBankAccount kasa = persistKasa();
        MasterDataItem nakit = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "PAYMENT_TYPE", "NAKIT").orElseThrow();

        PaymentDto request = new PaymentDto();
        request.setPaymentType("TAHSILAT");
        request.setPaymentMethod("NAKIT");
        request.setPartyType("CUSTOMER");
        request.setPartyId(customer.getId());
        request.setCashBankAccountId(kasa.getId());
        request.setAmount(new BigDecimal("250.00"));
        request.setPaymentDate(LocalDate.now());

        PaymentDto created = paymentController.create(request, null);

        assertThat(created.getPaymentMethodId()).isEqualTo(nakit.getId());
        assertThat(created.getPaymentMethod()).isEqualTo("NAKIT");
    }

    @Test
    void salesInvoiceCreate_withInvoiceTypeCode_resolvesSystemRowId() {
        Customer customer = persistCustomer();
        Warehouse warehouse = persistWarehouse();
        Product product = persistProduct(warehouse);
        MasterDataItem satis = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "INVOICE_TYPE", "SATIS").orElseThrow();

        InvoiceDto dto = new InvoiceDto();
        dto.setCustomerId(customer.getId());
        dto.setWarehouseId(warehouse.getId());
        dto.setInvoiceDate(LocalDate.now());
        dto.setPaymentType("CASH");
        dto.setInvoiceProfile("EARSIV");
        dto.setInvoiceType("SATIS");
        InvoiceItemDto item = new InvoiceItemDto();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("1"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        dto.setItems(List.of(item));

        InvoiceDto created = salesInvoiceController.create(dto);

        assertThat(created.getInvoiceTypeId()).isEqualTo(satis.getId());
        assertThat(created.getInvoiceType()).isEqualTo("SATIS");
    }

    /** bkz. V231 - KDV Oranı kararı (kullanıcı onayı): vat_rate_id YALNIZCA izleme amaçlı, hesaplama
     * (ve satırdaki vatRate) HER ZAMAN sayısal değerden gelir - id bunu asla ezmez/değiştirmez. */
    @Test
    void salesInvoiceCreate_withVatRate_resolvesTrackingIdWithoutAffectingCalculation() {
        Customer customer = persistCustomer();
        Warehouse warehouse = persistWarehouse();
        Product product = persistProduct(warehouse);
        MasterDataItem yirmi = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "VAT_RATE", "20").orElseThrow();

        InvoiceDto dto = new InvoiceDto();
        dto.setCustomerId(customer.getId());
        dto.setWarehouseId(warehouse.getId());
        dto.setInvoiceDate(LocalDate.now());
        dto.setPaymentType("CASH");
        dto.setInvoiceProfile("EARSIV");
        dto.setInvoiceType("SATIS");
        InvoiceItemDto item = new InvoiceItemDto();
        item.setProductId(product.getId());
        item.setQuantity(new BigDecimal("1"));
        item.setUnitPrice(new BigDecimal("100"));
        item.setVatRate(new BigDecimal("20"));
        dto.setItems(List.of(item));

        InvoiceDto created = salesInvoiceController.create(dto);

        assertThat(created.getItems()).hasSize(1);
        InvoiceItemDto createdItem = created.getItems().get(0);
        assertThat(createdItem.getVatRate()).isEqualByComparingTo(new BigDecimal("20"));
        assertThat(createdItem.getVatRateId()).isEqualTo(yirmi.getId());
    }

    @Test
    void productCreate_withVatRates_resolvesTrackingIds() {
        MasterDataItem yirmi = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "VAT_RATE", "20").orElseThrow();
        MasterDataItem bir = masterDataItemRepository
                .findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(COMPANY, "VAT_RATE", "1").orElseThrow();
        var request = new com.serp.web.dto.ProductDto();
        request.setProductName("MDLINK Test Ürün KDV " + (seq++));
        request.setUnit("BR-0001");
        request.setSalesPrice(new BigDecimal("100"));
        request.setPurchasePrice(new BigDecimal("60"));
        request.setSalesVatRate(new BigDecimal("20"));
        request.setPurchaseVatRate(new BigDecimal("1"));

        var created = productController.create(request);

        assertThat(created.getSalesVatRateId()).isEqualTo(yirmi.getId());
        assertThat(created.getPurchaseVatRateId()).isEqualTo(bir.getId());
    }

    // ------------------------------------------------------------------ yardımcılar

    private static String validVkn() {
        // Sabit VKN, geliştirme veritabanındaki gerçek bir cariyle çakışabiliyordu; her çağrıda sağlama basamağı
        // geçerli (GİB VKN algoritması), benzersiz bir VKN üretilir.
        long n = 100000000L + (System.nanoTime() % 800000000L);
        int[] d = String.valueOf(n).chars().map(c -> c - 48).toArray();
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            int t = (d[i] + (9 - i)) % 10;
            int v = (t * (1 << (9 - i))) % 9;
            sum += t != 0 && v == 0 ? 9 : v;
        }
        return n + "" + ((10 - sum % 10) % 10);
    }

    private Customer persistCustomer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("MDLINK-CUS-" + (seq++));
        c.setCompanyName("MDLINK Test Müşteri");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.saveAndFlush(c);
    }

    private CashBankAccount persistKasa() {
        CashBankAccount a = new CashBankAccount();
        a.setCompanyId(COMPANY);
        a.setAccountName("MDLINK Test Kasa " + (seq++));
        a.setAccountType(AccountType.KASA);
        a.setCurrency("TRY");
        a.setAccountCode("100.01");
        return cashBankAccountRepository.save(a);
    }

    private Warehouse persistWarehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("MDLINK Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false);
        w.setIsActive(true);
        return warehouseRepository.saveAndFlush(w);
    }

    private Product persistProduct(Warehouse w) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("MDLINK-" + (seq++));
        p.setProductName("MDLINK Test Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setPurchasePrice(new BigDecimal("60"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("100"));
        p.setDefaultWarehouseId(w.getId());
        return productRepository.saveAndFlush(p);
    }
}
