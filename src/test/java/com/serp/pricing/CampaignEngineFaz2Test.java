package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CategoryRepository;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.pricing.CampaignService;
import com.serp.service.pricing.PricingEngine;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignConditionDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 143 FAZ 2 - Kampanya (ürün/kategori bazlı PERCENTAGE/AMOUNT/TIERED)
 * çözümlemesi. Gerçek PostgreSQL, {@code @Transactional} rollback.
 *
 * <p>KRİTİK regresyon: mevcut {@code PricingEngineFaz3IntegrationTest} (23/23) bu testlerden
 * ETKİLENMEMELİDİR - CampaignEngine, PricingEngine.calculateLine()'ın iç zincirine dokunmaz. */
@SpringBootTest
@Transactional
class CampaignEngineFaz2Test {

    private static final Long COMPANY = 1L;

    @Autowired PricingEngine engine;
    @Autowired CampaignService campaignService;
    @Autowired ProductRepository productRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired CommercialAgreementRepository agreementRepository;

    private long seq = System.nanoTime() % 100000;

    private Product product(String salesPrice, Long categoryId) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M143E-" + (seq++));
        p.setProductName("M143 Kampanya Ürünü");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setCategoryId(categoryId);
        return productRepository.save(p);
    }

    private Category category() {
        Category c = new Category();
        c.setCompanyId(COMPANY);
        c.setName("M143E Kategori " + (seq++));
        c.setStatus(true);
        Category saved = categoryRepository.save(c);
        saved.setPath("/" + saved.getId() + "/");
        return categoryRepository.save(saved);
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M143E-" + (seq++));
        c.setCompanyName("M143 Test Müşteri");
        return customerRepository.save(c);
    }

    private LineInput line(Long productId, String qty, Long customerId) {
        LineInput l = new LineInput();
        l.setLineRef("L");
        l.setProductId(productId);
        l.setQuantity(new BigDecimal(qty));
        l.setPriceType("SALES");
        l.setPartyType("CUSTOMER");
        l.setPartyId(customerId);
        return l;
    }

    private CampaignDto campaign(String type, Integer priority, boolean stackable) {
        CampaignDto d = new CampaignDto();
        d.setCode("KMPE-" + (seq++));
        d.setName("Test");
        d.setCampaignType(type);
        d.setStartDate(LocalDateTime.now().minusDays(1));
        d.setEndDate(LocalDateTime.now().plusDays(1));
        d.setPriority(priority);
        d.setIsStackable(stackable);
        return d;
    }

    @Test
    void percentageCampaign_onCategory_appliesDiscountAndBadge() {
        Category cat = category();
        Product p = product("1000.00", cat.getId());
        CampaignDto dto = campaign("PERCENTAGE", 1, false);
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetCategoryId(cat.getId());
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("10"));
        dto.setRewards(List.of(reward));
        CampaignDto created = campaignService.create(COMPANY, dto);

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("900.00");
        assertThat(r.getBadges()).anyMatch(b -> b.getText().contains(created.getCode()));
        assertThat(r.getAppliedCampaignId()).isEqualTo(created.getId());
    }

    @Test
    void amountCampaign_onSpecificProduct_appliesFlatDiscount() {
        Product p = product("500.00", null);
        CampaignDto dto = campaign("AMOUNT", 1, false);
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetProductId(p.getId());
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountAmount(new BigDecimal("50"));
        dto.setRewards(List.of(reward));
        campaignService.create(COMPANY, dto);

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("450.00");
    }

    @Test
    void tieredCampaign_belowMinQuantity_notApplied_atThreshold_applied() {
        Product p = product("100.00", null);
        CampaignDto dto = campaign("TIERED", 1, false);
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetProductId(p.getId());
        cond.setMinQuantity(new BigDecimal("10"));
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("20"));
        dto.setRewards(List.of(reward));
        campaignService.create(COMPANY, dto);

        assertThat(engine.calculate(COMPANY, line(p.getId(), "5", null)).getNetUnitPrice()).isEqualByComparingTo("100.00");
        assertThat(engine.calculate(COMPANY, line(p.getId(), "10", null)).getNetUnitPrice()).isEqualByComparingTo("80.00");
    }

    @Test
    void expiredCampaign_notApplied() {
        Product p = product("200.00", null);
        CampaignDto dto = campaign("PERCENTAGE", 1, false);
        dto.setStartDate(LocalDateTime.now().minusDays(30));
        dto.setEndDate(LocalDateTime.now().minusDays(1)); // süresi dolmuş
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("50"));
        dto.setRewards(List.of(reward));
        campaignService.create(COMPANY, dto);

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("200.00");
        assertThat(r.getAppliedCampaignId()).isNull();
    }

    @Test
    void twoNonStackableCampaigns_onlyHighestPriorityWins() {
        Product p = product("100.00", null);
        CampaignDto a = campaign("PERCENTAGE", 5, false);
        CampaignRewardDto ra = new CampaignRewardDto();
        ra.setDiscountRate(new BigDecimal("10"));
        a.setRewards(List.of(ra));
        campaignService.create(COMPANY, a);

        CampaignDto b = campaign("PERCENTAGE", 1, false); // daha küçük = daha öncelikli
        CampaignRewardDto rb = new CampaignRewardDto();
        rb.setDiscountRate(new BigDecimal("30"));
        b.setRewards(List.of(rb));
        CampaignDto createdB = campaignService.create(COMPANY, b);

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("70.00"); // yalnızca %30 (b) uygulandı
        assertThat(r.getAppliedCampaignId()).isEqualTo(createdB.getId());
    }

    @Test
    void twoStackableCampaigns_compoundSequentially() {
        Product p = product("1000.00", null);
        CampaignDto a = campaign("PERCENTAGE", 1, true);
        CampaignRewardDto ra = new CampaignRewardDto();
        ra.setDiscountRate(new BigDecimal("10"));
        a.setRewards(List.of(ra));
        campaignService.create(COMPANY, a);

        CampaignDto b = campaign("PERCENTAGE", 2, true);
        CampaignRewardDto rb = new CampaignRewardDto();
        rb.setDiscountRate(new BigDecimal("10"));
        b.setRewards(List.of(rb));
        campaignService.create(COMPANY, b);

        // 1000 * 0.9 * 0.9 = 810.00 (bileşik, TOPLAMA değil - 1000*0.8=800 OLMAMALI)
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("810.00");
    }

    @Test
    void campaignAndCommercialAgreement_compound_matchesBaseTimesOneMinusKTimesOneMinusC() {
        Customer cust = customer();
        Product p = product("1000.00", null);

        CommercialAgreement ag = new CommercialAgreement();
        ag.setCompanyId(COMPANY);
        ag.setAgreementNo("M143E-AG-" + (seq++));
        ag.setVersion(1);
        ag.setPartyType(AgreementPartyType.CUSTOMER);
        ag.setPartyId(cust.getId());
        ag.setCurrency("TRY");
        ag.setPriority(100);
        ag.setStatus(AgreementStatus.ACTIVE);
        ag.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        ag.setValidTo(LocalDateTime.of(2030, 1, 1, 0, 0));
        CommercialAgreementRule rule = new CommercialAgreementRule();
        rule.setScopeType(RuleScopeType.PRODUCT);
        rule.setScopeId(p.getId());
        rule.setRuleType(PricingRuleType.DISCOUNT_PERCENT);
        rule.setValue(new BigDecimal("10")); // Cari %10
        rule.setCalculationOrder(1);
        rule.setIsActive(true);
        rule.setMinimumQuantity(BigDecimal.ZERO);
        ag.addRule(rule);
        agreementRepository.save(ag);

        CampaignDto dto = campaign("PERCENTAGE", 1, false);
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("10")); // Kampanya %10
        dto.setRewards(List.of(reward));
        campaignService.create(COMPANY, dto);

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", cust.getId()));
        // Base*(1-0.10)*(1-0.10) = 1000*0.9*0.9 = 810.00 - iskonto oranları TOPLANMADI (o zaman 800 olurdu).
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("810.00");
    }
}
