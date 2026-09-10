package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.PriceListRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WarehouseStockRepository;
import com.serp.service.SalesOrderService;
import com.serp.service.pricing.PricingValidityWindow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 131 (test.md GAP-21) - Fiyat Motoru belge entegrasyonu + madde 131
 * düzeltmelerinin uçtan uca doğrulaması (gerçek PostgreSQL, {@code @Transactional} rollback).
 *
 * <ul>
 *   <li><b>BUG-01 / LOGIC-01</b>: Satış Siparişi kaydında, istemci ham bir birim fiyat
 *       gönderse bile SUNUCU aktif cari sözleşmenin FIXED_PRICE'ını uygular.</li>
 *   <li><b>GAP-02</b>: {@code discount2} + {@code discountAmount} sipariş kaleminde saklanır
 *       ve {@code recalc} zincire dahil eder.</li>
 *   <li><b>CODE-09</b>: {@link PricingValidityWindow} gün-bazlı, her iki uç dahil pencere.</li>
 * </ul>
 */
@SpringBootTest
@Transactional
class Madde131PricingIntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService salesOrderService;
    @Autowired SalesOrderRepository salesOrderRepository;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CommercialAgreementRepository agreementRepository;
    @Autowired PriceListRepository priceListRepository;
    @Autowired WarehouseStockRepository warehouseStockRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void salesOrderSave_appliesServerResolvedAgreementPrice_ignoringClientUnitPrice() {
        Customer c = customer();
        Product p = product("1000.00");
        Warehouse w = warehouse();
        CommercialAgreement a = agreement(c.getId());
        a.addRule(rule(p.getId(), PricingRuleType.FIXED_PRICE, "250.00"));
        agreementRepository.saveAndFlush(a);

        // istemci 999 gönderir; sunucu sözleşme fiyatı 250'yi uygulamalı (RULE-001).
        SalesOrder saved = salesOrderService.create(COMPANY, 1L, order(c, w, p, "4", "999.00"));

        SalesOrderItem item = salesOrderRepository.findById(saved.getId()).orElseThrow().getItems().get(0);
        assertThat(item.getUnitPrice()).isEqualByComparingTo("250.00");
        // net = 4 * 250 = 1000
        assertThat(saved.getNetTotal()).isEqualByComparingTo("1000.00");
    }

    @Test
    void salesOrderSave_withoutAgreement_keepsClientPrice_butStoresDiscountChain() {
        Customer c = customer();
        Product p = product("1000.00");
        Warehouse w = warehouse();

        SalesOrder o = order(c, w, p, "10", "100.00");
        SalesOrderItem line = o.getItems().get(0);
        line.setDiscountRate(new BigDecimal("10"));   // %10
        line.setDiscount2(new BigDecimal("5"));       // %5
        line.setDiscountAmount(new BigDecimal("15")); // 15 TL

        SalesOrder saved = salesOrderService.create(COMPANY, 1L, o);
        SalesOrderItem re = salesOrderRepository.findById(saved.getId()).orElseThrow().getItems().get(0);

        assertThat(re.getUnitPrice()).isEqualByComparingTo("100.00");
        assertThat(re.getDiscount2()).isEqualByComparingTo("5");
        assertThat(re.getDiscountAmount()).isEqualByComparingTo("15");
        // gross 1000 → %10 → 900 → %5 → 855 → -15 → 840
        assertThat(saved.getNetTotal()).isEqualByComparingTo("840.00");
    }

    @Test
    void pricingValidityWindow_isDayBased_andInclusiveOnBothEnds() {
        LocalDateTime from = LocalDate.of(2026, 6, 1).atStartOfDay();
        LocalDateTime to = LocalDate.of(2026, 6, 30).atTime(9, 0); // gün ortası saat
        assertThat(PricingValidityWindow.isActiveOn(from, to, LocalDate.of(2026, 6, 30))).isTrue();
        assertThat(PricingValidityWindow.isActiveOn(from, to, LocalDate.of(2026, 6, 1))).isTrue();
        assertThat(PricingValidityWindow.isActiveOn(from, to, LocalDate.of(2026, 7, 1))).isFalse();
        assertThat(PricingValidityWindow.isActiveOn(from, null, LocalDate.of(2099, 1, 1))).isTrue();
        assertThat(PricingValidityWindow.isExpiredAsOf(to, LocalDate.of(2026, 6, 30))).isFalse();
        assertThat(PricingValidityWindow.isExpiredAsOf(to, LocalDate.of(2026, 7, 1))).isTrue();
    }

    /** bkz. PROGRESS madde 158 F5 (spec §3 S7) - {@code isActiveAtInstant}: gerçek zaman-damgalı
     * (an) kıyas, gün'e yuvarlamadan. Gece yarısı sınırında fazladan 24 saat geçerlilik OLMAZ. */
    @Test
    void pricingValidityWindow_isActiveAtInstant_isTimestampPrecise() {
        LocalDateTime from = LocalDate.of(2026, 6, 1).atStartOfDay();
        LocalDateTime to = LocalDate.of(2026, 6, 30).atTime(17, 0); // 30 Haziran 17:00'de biter

        assertThat(PricingValidityWindow.isActiveAtInstant(from, to, LocalDate.of(2026, 6, 30).atTime(16, 59))).isTrue();
        assertThat(PricingValidityWindow.isActiveAtInstant(from, to, LocalDate.of(2026, 6, 30).atTime(17, 1))).isFalse();
        // gün-bazlı kıyas 30 Haziran 23:59'u hâlâ geçerli sayardı - instant kıyas saymıyor:
        assertThat(PricingValidityWindow.isActiveOn(from, to, LocalDate.of(2026, 6, 30))).isTrue();
        assertThat(PricingValidityWindow.isActiveAtInstant(from, to, LocalDate.of(2026, 6, 30).atTime(23, 59))).isFalse();
        // açık uçlar
        assertThat(PricingValidityWindow.isActiveAtInstant(from, null, LocalDate.of(2099, 1, 1).atStartOfDay())).isTrue();
        assertThat(PricingValidityWindow.isActiveAtInstant(null, to, LocalDate.of(2020, 1, 1).atStartOfDay())).isTrue();
    }

    @Test
    void priceListTierOverlap_isRejected() {
        // Kademe aralıkları çakışan bir fiyat listesi reddedilmeli (GAP-11).
        Product p = product("100.00");
        com.serp.web.dto.pricing.PricingAdminDtos.PriceListDto dto =
                new com.serp.web.dto.pricing.PricingAdminDtos.PriceListDto();
        dto.setCode("PL-OVL-" + (seq++));
        dto.setName("Çakışan Kademe");
        dto.setPriceType("SALES");
        com.serp.web.dto.pricing.PricingAdminDtos.PriceListItemDto a = new com.serp.web.dto.pricing.PricingAdminDtos.PriceListItemDto();
        a.setProductId(p.getId());
        a.setMinimumQuantity(new BigDecimal("1"));
        a.setMaximumQuantity(new BigDecimal("10"));
        a.setUnitPrice(new BigDecimal("90"));
        com.serp.web.dto.pricing.PricingAdminDtos.PriceListItemDto b = new com.serp.web.dto.pricing.PricingAdminDtos.PriceListItemDto();
        b.setProductId(p.getId());
        b.setMinimumQuantity(new BigDecimal("8")); // 1..10 ile çakışır
        b.setMaximumQuantity(new BigDecimal("20"));
        b.setUnitPrice(new BigDecimal("80"));
        dto.setItems(java.util.List.of(a, b));

        com.serp.service.pricing.PriceListService priceListService = priceListService();
        assertThatThrownBy(() -> priceListService.create(COMPANY, dto))
                .isInstanceOf(com.serp.service.BusinessRuleViolationException.class)
                .hasMessageContaining("çakış");
    }

    @Autowired com.serp.service.pricing.PriceListService priceListServiceBean;

    private com.serp.service.pricing.PriceListService priceListService() {
        return priceListServiceBean;
    }

    // ---- helpers ----

    private SalesOrder order(Customer c, Warehouse w, Product p, String qty, String price) {
        SalesOrder o = new SalesOrder();
        o.setCustomerId(c.getId());
        o.setWarehouseId(w.getId());
        o.setOrderDate(LocalDate.now());
        SalesOrderItem it = new SalesOrderItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal(qty));
        it.setUnitPrice(new BigDecimal(price));
        it.setVatRate(new BigDecimal("20"));
        it.setOrder(o);
        o.getItems().add(it);
        return o;
    }

    private CommercialAgreement agreement(Long customerId) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(COMPANY);
        a.setAgreementNo("M131-AGR-" + (seq++));
        a.setVersion(1);
        a.setPartyType(AgreementPartyType.CUSTOMER);
        a.setPartyId(customerId);
        a.setCurrency("TRY");
        a.setPriority(100);
        a.setStatus(AgreementStatus.ACTIVE);
        a.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        a.setValidTo(LocalDateTime.of(2035, 1, 1, 0, 0));
        return a;
    }

    private CommercialAgreementRule rule(Long productId, PricingRuleType type, String value) {
        CommercialAgreementRule r = new CommercialAgreementRule();
        r.setScopeType(RuleScopeType.PRODUCT);
        r.setScopeId(productId);
        r.setRuleType(type);
        r.setValue(new BigDecimal(value));
        r.setCalculationOrder(1);
        r.setIsActive(true);
        r.setMinimumQuantity(BigDecimal.ZERO);
        return r;
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M131-C-" + (seq++));
        c.setCompanyName("Madde131 Musteri");
        return customerRepository.saveAndFlush(c);
    }

    private Product product(String salesPrice) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M131-P-" + (seq++));
        p.setProductName("Madde131 Urun");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("1000"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Madde131 Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.saveAndFlush(w);
    }
}
