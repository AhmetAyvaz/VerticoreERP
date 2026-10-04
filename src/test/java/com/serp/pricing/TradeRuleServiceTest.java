package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.pricing.CommercialAgreementService;
import com.serp.service.pricing.PricingEngine;
import com.serp.service.pricing.TradeRuleService;
import com.serp.service.pricing.TradeRuleService.ProductConstraints;
import com.serp.web.dto.pricing.PricingAdminDtos.AgreementDto;
import com.serp.web.dto.pricing.PricingAdminDtos.AgreementRuleDto;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S1c - Cari Anlaşma ticari kısıt kuralları (asgari adet, adet adımı, asgari sepet, katalog görünürlüğü, kanal). */
@SpringBootTest
@Transactional
class TradeRuleServiceTest {

    private static final Long COMPANY = 1L;
    private static final LocalDate DATE = LocalDate.now();

    @Autowired TradeRuleService service;
    @Autowired PricingEngine engine;
    @Autowired CommercialAgreementService agreementService;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired CommercialAgreementRepository agreementRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void mostSpecificScopeWins_andStrictestAtSameSpecificity() {
        Product p = product();
        Customer c = customer();
        CommercialAgreement a = agreement(c.getId());
        a.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.MIN_QUANTITY, "10", null));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.MIN_QUANTITY, "5", null));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.QUANTITY_STEP, "6", null));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.QUANTITY_STEP, "12", null));
        agreementRepository.save(a);

        ProductConstraints k = service.productConstraints(COMPANY, c.getId(), p, "B2B", DATE);

        assertThat(k.minQuantity()).isEqualByComparingTo("5");   // PRODUCT, ALL_PRODUCTS'ı geçer
        assertThat(k.quantityStep()).isEqualByComparingTo("12"); // aynı özgüllükte kısıtlayıcı
        assertThat(k.visible()).isTrue();
        assertThat(TradeRuleService.checkQuantity(k, new BigDecimal("4"))).hasValueSatisfying(m -> assertThat(m).contains("Asgari"));
        assertThat(TradeRuleService.checkQuantity(k, new BigDecimal("18"))).hasValueSatisfying(m -> assertThat(m).contains("katları"));
        assertThat(TradeRuleService.checkQuantity(k, new BigDecimal("24"))).isEmpty();
    }

    @Test
    void channelRestriction_appliesOnlyToListedChannels_andUnknownChannelSkipsRestricted() {
        Product p = product();
        Customer c = customer();
        CommercialAgreement a = agreement(c.getId());
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.MIN_QUANTITY, "20", "B2B"));
        agreementRepository.save(a);

        assertThat(service.productConstraints(COMPANY, c.getId(), p, "B2B", DATE).minQuantity()).isEqualByComparingTo("20");
        assertThat(service.productConstraints(COMPANY, c.getId(), p, "B2C", DATE).minQuantity()).isNull();
        assertThat(service.productConstraints(COMPANY, c.getId(), p, null, DATE).minQuantity()).isNull();
    }

    @Test
    void hidden_winsOverVisibleAtSameSpecificity_butMoreSpecificVisibleWins() {
        Product p = product();
        Customer c = customer();
        CommercialAgreement a = agreement(c.getId());
        a.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.CATALOG_HIDDEN, "0", null));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.CATALOG_VISIBLE, "0", null)); // bayiye özel katalog
        agreementRepository.save(a);
        assertThat(service.productConstraints(COMPANY, c.getId(), p, "B2B", DATE).visible()).isTrue();
        assertThat(service.productConstraints(COMPANY, c.getId(), product(), "B2B", DATE).visible()).isFalse();

        CommercialAgreement b = agreement(customer().getId());
        Product q = product();
        Customer c2 = customerRepository.findById(b.getPartyId()).orElseThrow();
        b.addRule(rule(RuleScopeType.PRODUCT, q.getId(), PricingRuleType.CATALOG_HIDDEN, "0", null));
        b.addRule(rule(RuleScopeType.PRODUCT, q.getId(), PricingRuleType.CATALOG_VISIBLE, "0", null));
        agreementRepository.save(b);
        assertThat(service.productConstraints(COMPANY, c2.getId(), q, "B2B", DATE).visible()).isFalse();
    }

    @Test
    void minCartAmount_returnsLargest_orEmptyWithoutAgreement() {
        Customer c = customer();
        assertThat(service.minCartAmount(COMPANY, c.getId(), "B2B", DATE)).isEmpty();

        CommercialAgreement a = agreement(c.getId());
        a.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.MIN_CART_AMOUNT, "1500", null));
        a.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.MIN_CART_AMOUNT, "2500", "B2C"));
        agreementRepository.save(a);

        assertThat(service.minCartAmount(COMPANY, c.getId(), "B2B", DATE)).hasValueSatisfying(m -> {
            assertThat(m.amount()).isEqualByComparingTo("1500");
            assertThat(m.currency()).isEqualTo("TRY");
        });
        assertThat(service.minCartAmount(COMPANY, c.getId(), "B2C", DATE).orElseThrow().amount()).isEqualByComparingTo("2500");
    }

    @Test
    void constraintRules_neverAffectPricing() {
        Product p = product();
        Customer c = customer();
        CommercialAgreement a = agreement(c.getId());
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.MIN_QUANTITY, "50", null));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.CATALOG_HIDDEN, "0", null));
        agreementRepository.save(a);

        LineInput in = new LineInput();
        in.setLineRef("L");
        in.setProductId(p.getId());
        in.setQuantity(BigDecimal.ONE);
        in.setPriceType("SALES");
        in.setPartyType("CUSTOMER");
        in.setPartyId(c.getId());
        in.setDocumentDate(DATE);
        LineResult r = engine.calculate(COMPANY, in);

        assertThat(r.getPriceSourceType()).isEqualTo("PRODUCT_CARD");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("1000.00");
    }

    @Test
    void saveValidation_rejectsInvalidConstraintRules_andPersistsNormalizedChannels() {
        Customer c = customer();
        AgreementDto dto = new AgreementDto();
        dto.setAgreementNo("S1C-" + seq++);
        dto.setPartyType("CUSTOMER");
        dto.setPartyId(c.getId());
        dto.setCurrency("TRY");
        dto.setValidFrom(LocalDateTime.now().minusDays(1));
        dto.setValidTo(LocalDateTime.now().plusYears(1));
        dto.setPriority(100);

        dto.setRules(List.of(dtoRule("PRODUCT", 1L, "MIN_CART_AMOUNT", "100", null)));
        assertThatThrownBy(() -> agreementService.create(COMPANY, dto)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("tüm ürünler");
        dto.setRules(List.of(dtoRule("ALL_PRODUCTS", null, "MIN_QUANTITY", "0", null)));
        assertThatThrownBy(() -> agreementService.create(COMPANY, dto)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("sıfırdan büyük");
        dto.setRules(List.of(dtoRule("ALL_PRODUCTS", null, "MIN_QUANTITY", "5", "B2B,KARGO")));
        assertThatThrownBy(() -> agreementService.create(COMPANY, dto)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("kanal");
        dto.setRules(List.of(dtoRule("ALL_PRODUCTS", null, "DISCOUNT_PERCENT", "5", "B2B")));
        assertThatThrownBy(() -> agreementService.create(COMPANY, dto)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("yalnızca");

        dto.setRules(List.of(dtoRule("ALL_PRODUCTS", null, "MIN_QUANTITY", "5", " b2c , B2B,b2b")));
        AgreementDto saved = agreementService.create(COMPANY, dto);
        assertThat(saved.getRules().get(0).getValidChannels()).isEqualTo("B2B,B2C");
    }

    private static AgreementRuleDto dtoRule(String scope, Long scopeId, String type, String value, String channels) {
        AgreementRuleDto d = new AgreementRuleDto();
        d.setScopeType(scope);
        d.setScopeId(scopeId);
        d.setRuleType(type);
        d.setValue(new BigDecimal(value));
        d.setValidChannels(channels);
        return d;
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S1C-" + (seq++));
        p.setProductName("S1C Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("1000.00"));
        p.setPurchasePrice(new BigDecimal("1000.00"));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("S1C-C-" + (seq++));
        c.setCompanyName("S1C Müşteri");
        return customerRepository.save(c);
    }

    private CommercialAgreement agreement(Long customerId) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(COMPANY);
        a.setAgreementNo("S1C-" + (seq++));
        a.setVersion(1);
        a.setPartyType(AgreementPartyType.CUSTOMER);
        a.setPartyId(customerId);
        a.setCurrency("TRY");
        a.setPriority(100);
        a.setStatus(AgreementStatus.ACTIVE);
        a.setValidFrom(LocalDateTime.now().minusDays(1));
        a.setValidTo(LocalDateTime.now().plusYears(1));
        return a;
    }

    private CommercialAgreementRule rule(RuleScopeType scope, Long scopeId, PricingRuleType type, String value, String channels) {
        CommercialAgreementRule r = new CommercialAgreementRule();
        r.setScopeType(scope);
        r.setScopeId(scopeId);
        r.setRuleType(type);
        r.setValue(new BigDecimal(value));
        r.setCalculationOrder(1);
        r.setIsActive(true);
        r.setMinimumQuantity(BigDecimal.ZERO);
        r.setValidChannels(channels);
        return r;
    }
}
