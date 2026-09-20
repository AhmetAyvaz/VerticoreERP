package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.common.PartyGroup;
import com.serp.domain.common.PartyType;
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
import com.serp.repository.PartyGroupRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.pricing.PricingEngine;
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

/**
 * bkz. PROGRESS madde 158 (kullanıcı direktifi) — "Grup Bazlı Anlaşma": cariye DOĞRUDAN anlaşma
 * yoksa, carinin bağlı olduğu müşteri/tedarikçi grubunun anlaşmasına düşülür.
 */
@SpringBootTest
@Transactional
class Madde158GroupAgreementTest {

    private static final Long COMPANY = 1L;
    private static final LocalDate DATE = LocalDate.now();

    @Autowired PricingEngine engine;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired PartyGroupRepository partyGroupRepository;
    @Autowired CommercialAgreementRepository agreementRepository;
    @Autowired com.serp.service.pricing.CommercialAgreementService agreementService;

    private long seq = System.nanoTime() % 100000;

    @Test
    void customerWithoutDirectAgreement_fallsBackToGroupAgreement() {
        Product p = product("1000.00");
        PartyGroup group = customerGroup("VIP Bayi");
        Customer cust = customer(group.getId());

        // Grup anlaşması: bu ürün için sabit 700
        CommercialAgreement ga = agreement(AgreementPartyType.CUSTOMER_GROUP, group.getId());
        ga.addRule(rule(p.getId(), PricingRuleType.FIXED_PRICE, "700.00"));
        agreementRepository.save(ga);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), cust.getId()));
        assertThat(r.getPriceSourceType()).isEqualTo("COMMERCIAL_AGREEMENT");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("700.00");
        assertThat(r.getAgreementId()).isEqualTo(ga.getId());
    }

    @Test
    void directCustomerAgreement_winsOverGroupAgreement() {
        Product p = product("1000.00");
        PartyGroup group = customerGroup("VIP Bayi");
        Customer cust = customer(group.getId());

        CommercialAgreement ga = agreement(AgreementPartyType.CUSTOMER_GROUP, group.getId());
        ga.addRule(rule(p.getId(), PricingRuleType.FIXED_PRICE, "700.00"));
        agreementRepository.save(ga);

        // Cariye DOĞRUDAN anlaşma: 650 — grup anlaşmasını gölgeler
        CommercialAgreement da = agreement(AgreementPartyType.CUSTOMER, cust.getId());
        da.addRule(rule(p.getId(), PricingRuleType.FIXED_PRICE, "650.00"));
        agreementRepository.save(da);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), cust.getId()));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("650.00");
        assertThat(r.getAgreementId()).isEqualTo(da.getId());
    }

    @Test
    void customerWithoutGroup_noGroupFallback_usesProductCard() {
        Product p = product("1000.00");
        Customer cust = customer(null); // grubu yok

        // Başka bir gruba ait grup anlaşması bu cariyi ETKİLEMEZ
        PartyGroup otherGroup = customerGroup("Başka Grup");
        CommercialAgreement ga = agreement(AgreementPartyType.CUSTOMER_GROUP, otherGroup.getId());
        ga.addRule(rule(p.getId(), PricingRuleType.FIXED_PRICE, "1.00"));
        agreementRepository.save(ga);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), cust.getId()));
        assertThat(r.getPriceSourceType()).isEqualTo("PRODUCT_CARD");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("1000.00");
    }

    @Test
    void agreementService_rejectsGroupAgreementWithUnknownGroupId() {
        AgreementDto dto = new AgreementDto();
        dto.setPartyType("CUSTOMER_GROUP");
        dto.setPartyId(99_999_999L);
        dto.setCurrency("TRY");
        dto.setPriority(100);
        dto.setValidFrom(LocalDateTime.now());
        dto.setValidTo(LocalDateTime.now().plusYears(1));
        AgreementRuleDto rd = new AgreementRuleDto();
        rd.setScopeType("ALL_PRODUCTS");
        rd.setRuleType("DISCOUNT_PERCENT");
        rd.setValue(new BigDecimal("5"));
        dto.setRules(List.of(rd));

        assertThatThrownBy(() -> agreementService.create(COMPANY, dto))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("grup bulunamadı");
    }

    @Test
    void agreementService_acceptsGroupAgreement_andResolvesGroupNameAndScope() {
        PartyGroup group = customerGroup("Toptancılar");
        String groupName = group.getName();
        AgreementDto dto = new AgreementDto();
        dto.setPartyType("CUSTOMER_GROUP");
        dto.setPartyId(group.getId());
        dto.setCurrency("TRY");
        dto.setPriority(50);
        dto.setValidFrom(LocalDateTime.now());
        dto.setValidTo(LocalDateTime.now().plusYears(1));
        AgreementRuleDto rd = new AgreementRuleDto();
        rd.setScopeType("ALL_PRODUCTS");
        rd.setRuleType("DISCOUNT_PERCENT");
        rd.setValue(new BigDecimal("7.5"));
        dto.setRules(List.of(rd));

        AgreementDto created = agreementService.create(COMPANY, dto);
        assertThat(created.getPartyType()).isEqualTo("CUSTOMER_GROUP");
        assertThat(created.getPartyName()).isEqualTo(groupName);
        assertThat(agreementService.list(COMPANY, "GROUP")).anyMatch(a -> a.getId().equals(created.getId()));
        assertThat(agreementService.list(COMPANY, "PARTY")).noneMatch(a -> a.getId().equals(created.getId()));
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private void flush() {
        // @Transactional test - repo save + engine aynı tx; explicit flush gerekmez ama
        // engine sorguları için görünürlük garanti edilsin.
    }

    private LineInput line(Long productId, Long customerId) {
        LineInput l = new LineInput();
        l.setLineRef("L");
        l.setProductId(productId);
        l.setQuantity(BigDecimal.ONE);
        l.setPriceType("SALES");
        l.setPartyType("CUSTOMER");
        l.setPartyId(customerId);
        l.setDocumentDate(DATE);
        return l;
    }

    private Product product(String salesPrice) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M158G-" + (seq++));
        p.setProductName("M158G Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private PartyGroup customerGroup(String name) {
        PartyGroup g = new PartyGroup();
        g.setCompanyId(COMPANY);
        g.setPartyType(PartyType.CUSTOMER);
        g.setName(name + " " + (seq++));
        g.setGroupNo("T-" + System.nanoTime());
        return partyGroupRepository.save(g);
    }

    private Customer customer(Long groupId) {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M158G-C-" + (seq++));
        c.setCompanyName("M158G Müşteri");
        c.setCustomerGroupId(groupId);
        return customerRepository.save(c);
    }

    private CommercialAgreement agreement(AgreementPartyType pt, Long partyId) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(COMPANY);
        a.setAgreementNo("M158G-" + pt + "-" + (seq++));
        a.setVersion(1);
        a.setPartyType(pt);
        a.setPartyId(partyId);
        a.setCurrency("TRY");
        a.setPriority(100);
        a.setStatus(AgreementStatus.ACTIVE);
        a.setValidFrom(LocalDateTime.now().minusDays(1));
        a.setValidTo(LocalDateTime.now().plusYears(1));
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
}
