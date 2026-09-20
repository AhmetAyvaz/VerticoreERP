package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.sales.Invoice;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 130 - E2E / yıkıcı test bulgularının (test.md) regresyon testleri.
 * Gerçek PostgreSQL, {@code @Transactional} rollback.
 *
 * <ul>
 *   <li>BUG-C-001 / BUG-L-001: fatura kalemi KDV beyaz listesi + null reddi
 *       ({@link OrderReferenceValidator#requireExplicitAllowedVatRates}).</li>
 *   <li>BUG-C-005: pasif (is_active=false) ürün/depo sipariş kalemine eklenemez.</li>
 *   <li>BUG-C-002 / BUG-C-003: Invoice + CashBankAccount optimistic locking.</li>
 *   <li>OBS-C-007/SIS-06: müşteri risk projeksiyonu cari bakiye + yeni belge + açık siparişleri
 *       içerir (bkz. madde 242 SIS-06 düzeltmesi - "onaylı-ama-GİB-onaysız faturalar" terimi
 *       KALDIRILDI, çünkü customer.balance zaten fatura ONAY anında güncellenir - GİB onayından
 *       BAĞIMSIZ - bu terim eskiden aynı tutarı İKİNCİ KEZ saydırıyordu).</li>
 * </ul>
 */
@SpringBootTest
@Transactional
class Madde130E2EFindingsTest {

    private static final Long COMPANY = 1L;

    @Autowired OrderReferenceValidator orderReferenceValidator;
    @Autowired SalesRuleValidationService salesRuleValidationService;
    @Autowired SalesOrderService salesOrderService;
    @Autowired SystemParameterService systemParameterService;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired CashBankAccountRepository cashBankAccountRepository;
    @Autowired EntityManager entityManager;

    // ─────────────── BUG-C-001 / BUG-L-001 · fatura KDV doğrulaması ───────────────

    @Test
    void invoiceVat_nullRate_isRejected() {
        assertThatThrownBy(() -> orderReferenceValidator.requireExplicitAllowedVatRates(
                COMPANY, java.util.Arrays.asList(new BigDecimal("20"), null)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("geçerli bir KDV oranı seçilmedi");
    }

    @Test
    void invoiceVat_nonWhitelistedRate_isRejected() {
        assertThatThrownBy(() -> orderReferenceValidator.requireExplicitAllowedVatRates(
                COMPANY, List.of(new BigDecimal("18"))))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Geçersiz KDV oranı");
    }

    @Test
    void invoiceVat_allowedRates_pass() {
        assertThatCode(() -> orderReferenceValidator.requireExplicitAllowedVatRates(
                COMPANY, List.of(new BigDecimal("0"), new BigDecimal("10"), new BigDecimal("20"))))
                .doesNotThrowAnyException();
    }

    // ─────────────── BUG-C-005 · pasif ürün / depo ───────────────

    @Test
    void order_withInactiveProduct_isRejected() {
        Customer c = customer();
        Product p = product();
        p.setIsActive(false);
        productRepository.saveAndFlush(p);
        Warehouse w = warehouse();

        assertThatThrownBy(() -> salesOrderService.create(COMPANY, 1L, order(c, w, p)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Pasif ürün");
    }

    @Test
    void order_withInactiveWarehouse_isRejected() {
        Customer c = customer();
        Product p = product();
        Warehouse w = warehouse();
        w.setIsActive(false);
        warehouseRepository.saveAndFlush(w);

        assertThatThrownBy(() -> salesOrderService.create(COMPANY, 1L, order(c, w, p)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Pasif depo");
    }

    // ─────────────── BUG-C-002 / BUG-C-003 · optimistic locking ───────────────

    @Test
    void invoice_staleWrite_throwsOptimisticLock() {
        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("MADDE130-INV-" + System.nanoTime());
        inv.setInvoiceDate(LocalDate.now());
        inv.setNetTotal(BigDecimal.TEN);
        inv.setVatTotal(BigDecimal.ZERO);
        inv.setGrandTotal(BigDecimal.TEN);
        Invoice saved = invoiceRepository.saveAndFlush(inv);
        entityManager.clear();

        Invoice stale = invoiceRepository.findById(saved.getId()).orElseThrow();
        entityManager.createNativeQuery("UPDATE invoices SET version = version + 1 WHERE id = :id")
                .setParameter("id", saved.getId())
                .executeUpdate();

        stale.setNotes("bayat");
        assertThatThrownBy(() -> invoiceRepository.saveAndFlush(stale))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void cashBankAccount_atomicBalanceDelta_noLostUpdate() {
        // bkz. PROGRESS madde 131 (test.md CODE-07) - @Version yerine ATOMİK native UPDATE:
        // ardışık delta'lar kayıp güncelleme olmadan birikir; koşullu UPDATE negatife düşürmez.
        CashBankAccount acc = new CashBankAccount();
        acc.setCompanyId(COMPANY);
        acc.setAccountName("MADDE131-KASA-" + System.nanoTime());
        acc.setAccountType(AccountType.KASA);
        acc.setCurrentBalance(new BigDecimal("500"));
        CashBankAccount saved = cashBankAccountRepository.saveAndFlush(acc);
        entityManager.clear();

        cashBankAccountRepository.applyBalanceDelta(saved.getId(), new BigDecimal("300"));
        cashBankAccountRepository.applyBalanceDelta(saved.getId(), new BigDecimal("-100"));
        int blocked = cashBankAccountRepository.applyBalanceDeltaIfNonNegative(saved.getId(), new BigDecimal("-9999"));
        entityManager.clear();

        assertThat(blocked).isZero();
        assertThat(cashBankAccountRepository.findById(saved.getId()).orElseThrow().getCurrentBalance())
                .isEqualByComparingTo("700"); // 500 + 300 - 100
    }

    // ─────────────── OBS-C-007 · risk projeksiyonu ───────────────

    @Test
    void riskLimit_projectsBalancePlusNewInvoiceWithoutDoubleCounting() {
        String original = systemParameterService.getString(COMPANY, "SALES_CUST_RISK_EXCEEDED_ACTION", "ALLOW");
        setParam("SALES_CUST_RISK_EXCEEDED_ACTION", "BLOCK");
        try {
            Customer c = customer();
            // bkz. SIS-06 düzeltmesi sonrası GERÇEKÇİ kurgu: customer.balance zaten fatura ONAY
            // anında güncellenmiş DURUMU temsil eder (SalesInvoiceService#approve ile AYNI ilke -
            // GİB onayından BAĞIMSIZ) - eskiden bu senaryoda AYRICA bir "açık fatura" terimi
            // eklenip 500 İKİNCİ KEZ sayılıyordu.
            c.setBalance(new BigDecimal("900"));
            c.setRiskLimit(new BigDecimal("1000"));
            customerRepository.saveAndFlush(c);

            // 900 (bakiye, onaylı fatura zaten dahil) + 200 (yeni) = 1100 > 1000 → bloke
            assertThatThrownBy(() ->
                    salesRuleValidationService.validateRiskLimit(COMPANY, c.getId(), new BigDecimal("200")))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("risk limiti");

            // 900 + 90 = 990 <= 1000 -> cift sayim OLSAYDI (900+500+90) bloke olurdu, olmamali.
            assertThatCode(() ->
                    salesRuleValidationService.validateRiskLimit(COMPANY, c.getId(), new BigDecimal("90")))
                    .doesNotThrowAnyException();
        } finally {
            setParam("SALES_CUST_RISK_EXCEEDED_ACTION", original);
        }
    }

    // ─────────────────────────────── helpers ───────────────────────────────

    private void setParam(String key, String value) {
        entityManager.createNativeQuery(
                        "UPDATE system_parameters SET param_value = :v WHERE company_id = :c AND param_key = :k")
                .setParameter("v", value)
                .setParameter("c", COMPANY)
                .setParameter("k", key)
                .executeUpdate();
        entityManager.flush();
        entityManager.clear();
    }

    private SalesOrder order(Customer c, Warehouse w, Product p) {
        SalesOrder o = new SalesOrder();
        o.setCustomerId(c.getId());
        o.setWarehouseId(w.getId());
        o.setOrderDate(LocalDate.now());
        SalesOrderItem it = new SalesOrderItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("2"));
        it.setUnitPrice(new BigDecimal("50"));
        it.setVatRate(new BigDecimal("20"));
        it.setOrder(o);
        o.getItems().add(it);
        return o;
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("MADDE130-" + System.nanoTime());
        c.setCompanyName("Madde130 Test");
        c.setBalance(BigDecimal.ZERO);
        return customerRepository.saveAndFlush(c);
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("MADDE130-" + System.nanoTime());
        p.setProductName("Madde130 Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100"));
        p.setPurchasePrice(new BigDecimal("60"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("100"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        p.setIsActive(true);
        return productRepository.saveAndFlush(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Madde130 Depo " + System.nanoTime());
        w.setWarehouseType(WarehouseType.FIXED);
        w.setIsDefault(false);
        w.setIsActive(true);
        return warehouseRepository.saveAndFlush(w);
    }
}
