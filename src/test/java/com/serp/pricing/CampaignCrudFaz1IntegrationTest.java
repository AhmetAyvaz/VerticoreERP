package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
import com.serp.repository.CategoryRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.pricing.CampaignService;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignConditionDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 143 FAZ 1 - Kampanya CRUD (mevcut "Fiyat ve İndirimler" - madde 126 -
 * motoruna additive katman). Gerçek PostgreSQL, {@code @Transactional} rollback. */
@SpringBootTest
@Transactional
class CampaignCrudFaz1IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired CampaignService campaignService;
    @Autowired ProductRepository productRepository;
    @Autowired CategoryRepository categoryRepository;

    private long seq = System.nanoTime() % 100000;

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M143-" + (seq++));
        p.setProductName("M143 Ürün");
        p.setUnit("ADET");
        p.setCurrentStock(new BigDecimal("100"));
        return productRepository.save(p);
    }

    private Category category() {
        Category c = new Category();
        c.setCompanyId(COMPANY);
        c.setName("M143 Kategori " + (seq++));
        return categoryRepository.save(c);
    }

    private CampaignDto baseDto(String type) {
        CampaignDto d = new CampaignDto();
        d.setCode("KMP-" + (seq++));
        d.setName("Test Kampanyası");
        d.setCampaignType(type);
        d.setStartDate(LocalDateTime.now().minusDays(1));
        d.setEndDate(LocalDateTime.now().plusDays(30));
        d.setPriority(1);
        return d;
    }

    @Test
    void create_percentageCampaign_withCategoryCondition_andReward() {
        Category cat = category();
        CampaignDto dto = baseDto("PERCENTAGE");
        CampaignConditionDto cond = new CampaignConditionDto();
        cond.setTargetCategoryId(cat.getId());
        dto.setConditions(List.of(cond));
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setDiscountRate(new BigDecimal("10"));
        dto.setRewards(List.of(reward));

        CampaignDto created = campaignService.create(COMPANY, dto);
        assertThat(created.getId()).isNotNull();
        assertThat(created.getCurrentUsageCount()).isEqualTo(0);
        assertThat(created.getConditions()).hasSize(1);
        assertThat(created.getConditions().get(0).getTargetCategoryName()).isEqualTo(cat.getName());
        assertThat(created.getRewards()).hasSize(1);
        assertThat(created.getRewards().get(0).getDiscountRate()).isEqualByComparingTo("10");
        assertThat(created.getIsActive()).isTrue();
    }

    @Test
    void duplicateCode_rejected() {
        CampaignDto a = baseDto("PERCENTAGE");
        a.setRewards(List.of(rewardWithRate("5")));
        String code = a.getCode();
        campaignService.create(COMPANY, a);

        CampaignDto b = baseDto("AMOUNT");
        b.setCode(code);
        b.setRewards(List.of(rewardWithRate("5")));
        assertThatThrownBy(() -> campaignService.create(COMPANY, b)).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void basketType_withoutMinAmountCondition_rejected() {
        CampaignDto dto = baseDto("BASKET");
        dto.setRewards(List.of(rewardWithRate("5")));
        assertThatThrownBy(() -> campaignService.create(COMPANY, dto)).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void promotionType_withoutGiftProduct_rejected() {
        CampaignDto dto = baseDto("PROMOTION");
        dto.setRewards(List.of(rewardWithRate("5")));
        assertThatThrownBy(() -> campaignService.create(COMPANY, dto)).isInstanceOf(BusinessRuleViolationException.class);
    }

    /** bkz. test.md WARNING-1 - negatif / sıfır / %100 üstü indirim oranı yazma anında reddedilir. */
    @Test
    void invalidRewardRate_rejected() {
        for (String bad : new String[] {"-9999", "0", "150"}) {
            CampaignDto dto = baseDto("PERCENTAGE");
            dto.setRewards(List.of(rewardWithRate(bad)));
            assertThatThrownBy(() -> campaignService.create(COMPANY, dto))
                    .as("oran=%s reddedilmeli", bad)
                    .isInstanceOf(BusinessRuleViolationException.class);
        }
        CampaignDto neg = baseDto("AMOUNT");
        CampaignRewardDto r = new CampaignRewardDto();
        r.setDiscountAmount(new java.math.BigDecimal("-50"));
        neg.setRewards(List.of(r));
        assertThatThrownBy(() -> campaignService.create(COMPANY, neg)).isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void update_setActive_delete_lifecycle() {
        Product p = product();
        CampaignDto dto = baseDto("PROMOTION");
        CampaignRewardDto reward = new CampaignRewardDto();
        reward.setGiftProductId(p.getId());
        reward.setGiftQuantity(BigDecimal.ONE);
        dto.setRewards(List.of(reward));
        CampaignDto created = campaignService.create(COMPANY, dto);

        CampaignDto deactivated = campaignService.setActive(COMPANY, created.getId(), false);
        assertThat(deactivated.getIsActive()).isFalse();

        created.setName("Güncellenmiş Ad");
        CampaignDto updated = campaignService.update(COMPANY, created.getId(), created);
        assertThat(updated.getName()).isEqualTo("Güncellenmiş Ad");

        campaignService.delete(COMPANY, created.getId());
        assertThatThrownBy(() -> campaignService.get(COMPANY, created.getId())).isInstanceOf(IllegalArgumentException.class);
    }

    private CampaignRewardDto rewardWithRate(String rate) {
        CampaignRewardDto r = new CampaignRewardDto();
        r.setDiscountRate(new BigDecimal(rate));
        return r;
    }
}
