package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.pricing.CampaignService;
import com.serp.service.pricing.PricingEngine;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignConditionDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationLineDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationRequest;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationResult;
import com.serp.web.dto.pricing.PricingDtos.CalculateRequest;
import com.serp.web.dto.pricing.PricingDtos.CalculateResponse;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 8 - "Sepete Başka Ürün Eklenince Tetiklenen" kampanya
 * koşulu ({@code CampaignCondition.triggerByOtherLine}) ve "Müşteri" hedef tipi
 * ({@code targetCustomerId}). Gerçek PostgreSQL, {@code @Transactional} rollback.
 *
 * <p>KRİTİK regresyon: mevcut {@code CampaignEngineFaz2Test} satır-yerel senaryoları bu
 * değişiklikten ETKİLENMEMELİDİR - {@code applyTriggerCampaigns} TAMAMEN ADDITIVE bir ikinci
 * geçiştir, satır-yerel {@code matches()} akışına dokunmaz.
 */
@SpringBootTest
@Transactional
class CampaignTriggerFaz6Test {

    private static final Long COMPANY = 1L;

    @Autowired PricingEngine engine;
    @Autowired CampaignService campaignService;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;

    private long seq = System.nanoTime() % 100000;

    private Product product(String salesPrice) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M8TRG-" + (seq++));
        p.setProductName("M8 Tetikleme Ürünü");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M8TRG-" + (seq++));
        c.setCompanyName("M8 Tetikleme Müşterisi");
        return customerRepository.save(c);
    }

    private LineInput line(String ref, Long productId, String qty) {
        LineInput l = new LineInput();
        l.setLineRef(ref);
        l.setProductId(productId);
        l.setQuantity(new BigDecimal(qty));
        l.setPriceType("SALES");
        return l;
    }

    private CampaignDto campaign(String type) {
        CampaignDto d = new CampaignDto();
        d.setCode("KMP8TRG-" + (seq++));
        d.setName("Tetiklemeli Test");
        d.setCampaignType(type);
        d.setStartDate(LocalDateTime.now().minusDays(1));
        d.setEndDate(LocalDateTime.now().plusDays(1));
        d.setPriority(1);
        d.setIsStackable(false);
        return d;
    }

    @Test
    void triggerCondition_appliesDiscountToDifferentLine_whenTriggerProductPresent() {
        Product trigger = product("100.00");
        Product target = product("200.00");

        CampaignDto dto = campaign("PERCENTAGE");
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetProductId(trigger.getId());
        cond.setTriggerByOtherLine(true);
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("10"));
        reward.setGiftProductId(target.getId()); // trigger modunda "hedef satır" anlamına gelir
        dto.setRewards(List.of(reward));
        CampaignDto created = campaignService.create(COMPANY, dto);

        CalculateRequest req = new CalculateRequest();
        req.setLines(List.of(line("A", trigger.getId(), "1"), line("B", target.getId(), "1")));
        CalculateResponse resp = engine.calculateBatch(COMPANY, req);

        LineResult triggerResult = resp.getLines().stream().filter(r -> "A".equals(r.getLineRef())).findFirst().orElseThrow();
        LineResult targetResult = resp.getLines().stream().filter(r -> "B".equals(r.getLineRef())).findFirst().orElseThrow();

        // tetikleyici ürünün KENDİ satırı ETKİLENMEZ (bu kampanyada line-local eşleşme yok).
        assertThat(triggerResult.getNetUnitPrice()).isEqualByComparingTo("100.00");
        // hedef (giftProductId) ürünün satırı %10 indirim alır.
        assertThat(targetResult.getNetUnitPrice()).isEqualByComparingTo("180.00");
        assertThat(targetResult.getAppliedCampaignId()).isEqualTo(created.getId());
        assertThat(targetResult.getBadges()).anyMatch(b -> b.getText().contains(created.getCode()));
    }

    @Test
    void triggerCondition_doesNotApply_whenTriggerProductAbsentFromDocument() {
        Product trigger = product("100.00");
        Product target = product("200.00");

        CampaignDto dto = campaign("PERCENTAGE");
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetProductId(trigger.getId());
        cond.setTriggerByOtherLine(true);
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("10"));
        reward.setGiftProductId(target.getId());
        dto.setRewards(List.of(reward));
        campaignService.create(COMPANY, dto);

        // yalnızca hedef ürün sepette - tetikleyici YOK.
        CalculateRequest req = new CalculateRequest();
        req.setLines(List.of(line("B", target.getId(), "1")));
        CalculateResponse resp = engine.calculateBatch(COMPANY, req);

        LineResult targetResult = resp.getLines().stream().filter(r -> "B".equals(r.getLineRef())).findFirst().orElseThrow();
        assertThat(targetResult.getNetUnitPrice()).isEqualByComparingTo("200.00");
        assertThat(targetResult.getAppliedCampaignId()).isNull();
    }

    @Test
    void triggerOnlyCondition_neverMatchesLineLocally_evenForTriggerProductsOwnLine() {
        // bkz. CampaignEngine#matches - TÜM koşulları tetikleyici olan bir kampanya, tetikleyici
        // ürünün KENDİ satırında bile line-local eşleşmemeli (yalnızca cross-line geçişte işlenir).
        Product trigger = product("50.00");
        CampaignDto dto = campaign("PERCENTAGE");
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetProductId(trigger.getId());
        cond.setTriggerByOtherLine(true);
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("50"));
        reward.setGiftProductId(trigger.getId());
        dto.setRewards(List.of(reward));
        campaignService.create(COMPANY, dto);

        // Tetikleyici ürün TEK BAŞINA sepette - kendi kendini tetikler (targetProductId==giftProductId,
        // productIdsInDoc onu içerir) - bu durumda İNDİRİM UYGULANIR (kendi satırı hem tetikleyici hem hedef).
        LineResult r = engine.calculate(COMPANY, line("A", trigger.getId(), "1"));
        // Tekil calculate() yolu applyCampaigns'i YALNIZCA 1 satırlık listeyle çağırır - bu da
        // productIdsInDoc'a trigger.getId()'yi ekler, dolayısıyla tetiklenir.
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("25.00");
    }

    @Test
    void targetCustomerCondition_matchesOnlyThatSpecificCustomer() {
        Customer targetCustomer = customer();
        Customer otherCustomer = customer();
        Product p = product("100.00");

        CampaignDto dto = campaign("PERCENTAGE");
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetCustomerId(targetCustomer.getId());
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("20"));
        dto.setRewards(List.of(reward));
        campaignService.create(COMPANY, dto);

        LineInput matchLine = line("A", p.getId(), "1");
        matchLine.setPartyType("CUSTOMER");
        matchLine.setPartyId(targetCustomer.getId());
        assertThat(engine.calculate(COMPANY, matchLine).getNetUnitPrice()).isEqualByComparingTo("80.00");

        LineInput otherLine = line("B", p.getId(), "1");
        otherLine.setPartyType("CUSTOMER");
        otherLine.setPartyId(otherCustomer.getId());
        assertThat(engine.calculate(COMPANY, otherLine).getNetUnitPrice()).isEqualByComparingTo("100.00");
    }

    @Test
    void simulate_multiLineCart_appliesTriggerDiscountToTargetLineOnly() {
        Product trigger = product("100.00");
        Product target = product("200.00");

        CampaignDto dto = campaign("PERCENTAGE");
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetProductId(trigger.getId());
        cond.setTriggerByOtherLine(true);
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("10"));
        reward.setGiftProductId(target.getId());
        dto.setRewards(List.of(reward));

        CampaignSimulationRequest req = new CampaignSimulationRequest();
        req.setCampaign(dto);
        CampaignSimulationLineDto l1 = new CampaignSimulationLineDto();
        l1.setProductId(trigger.getId());
        l1.setQuantity(BigDecimal.ONE);
        CampaignSimulationLineDto l2 = new CampaignSimulationLineDto();
        l2.setProductId(target.getId());
        l2.setQuantity(BigDecimal.ONE);
        req.setLines(List.of(l1, l2));

        CampaignSimulationResult result = campaignService.simulate(COMPANY, req);
        assertThat(result.isMatched()).isTrue();
        var targetLine = result.getLines().stream().filter(lr -> target.getId().equals(lr.getProductId())).findFirst().orElseThrow();
        var triggerLine = result.getLines().stream().filter(lr -> trigger.getId().equals(lr.getProductId())).findFirst().orElseThrow();
        assertThat(targetLine.isMatched()).isTrue();
        assertThat(targetLine.getFinalPrice()).isEqualByComparingTo("180.00");
        assertThat(triggerLine.isMatched()).isFalse();
        assertThat(triggerLine.getFinalPrice()).isEqualByComparingTo("100.00");
    }
}
