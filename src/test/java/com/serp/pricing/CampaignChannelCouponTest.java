package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.pricing.CampaignService;
import com.serp.service.pricing.PricingEngine;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S1d - Kampanya geçerli kanallar + kupon kodu. Göreli karşılaştırma: dev DB'deki diğer kampanyalardan bağımsız. */
@SpringBootTest
@Transactional
class CampaignChannelCouponTest {

    private static final Long COMPANY = 1L;

    @Autowired PricingEngine engine;
    @Autowired CampaignService campaignService;
    @Autowired ProductRepository productRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void channelRestrictedCampaign_appliesOnlyOnListedChannels() {
        Product p = product();
        campaign("B2B", null, "20");

        BigDecimal b2b = price(p, "b2b", null);
        BigDecimal other = price(p, "MARKETPLACE", null);

        assertThat(b2b).isLessThan(other);
        assertThat(price(p, null, null)).isEqualByComparingTo(other); // kanal yok = ERP siparişi, B2B kampanyası uygulanmaz
    }

    @Test
    void unrestrictedChannels_includeErpSalesOrderWhenChannelUnknown() {
        Product p = product();
        BigDecimal baseline = price(p, "B2C", null);
        campaign("SALES_ORDER,B2C", null, "20");

        assertThat(price(p, null, null)).isLessThan(baseline); // kanal null → SALES_ORDER
        assertThat(price(p, "B2C", null)).isLessThan(baseline);
        assertThat(price(p, "POS", null)).isEqualByComparingTo(baseline);
    }

    @Test
    void couponCampaign_appliesOnlyWithTheRightCode_caseInsensitive() {
        Product p = product();
        BigDecimal baseline = price(p, "B2C", null);
        String code = "YAZ" + seq;
        CampaignDto created = campaign(null, " " + code.toLowerCase() + " ", "20");

        assertThat(created.getCouponCode()).isEqualTo(code);
        assertThat(price(p, "B2C", null)).isEqualByComparingTo(baseline);
        assertThat(price(p, "B2C", "YANLIS")).isEqualByComparingTo(baseline);
        assertThat(price(p, "B2C", code.toLowerCase())).isLessThan(baseline);
    }

    @Test
    void couponCodeMustBeUnique_andChannelsValidated() {
        String code = "UNIQ" + seq;
        campaign(null, code, "5");
        assertThatThrownBy(() -> campaign(null, code.toLowerCase(), "5")).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("kupon");
        assertThatThrownBy(() -> campaign(null, "a!", "5")).isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> campaign("KARGO", null, "5")).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("kanal");
        assertThat(campaign(" b2c , B2B", null, "5").getValidChannels()).isEqualTo("B2B,B2C");
        // Türkçe yerelde "i".toUpperCase() = "İ" olurdu; kupon kodu yerelden bağımsız büyütülmeli
        long n = seq;
        assertThat(campaign(null, "indirim" + n, "5").getCouponCode()).isEqualTo("INDIRIM" + n);
    }

    private BigDecimal price(Product p, String channel, String coupon) {
        LineInput in = new LineInput();
        in.setLineRef("L");
        in.setProductId(p.getId());
        in.setQuantity(BigDecimal.ONE);
        in.setPriceType("SALES");
        in.setDocumentDate(LocalDate.now());
        in.setChannel(channel);
        in.setCouponCode(coupon);
        return engine.calculate(COMPANY, in).getNetUnitPrice();
    }

    private CampaignDto campaign(String channels, String coupon, String ratePct) {
        CampaignDto d = new CampaignDto();
        d.setCode("S1D-" + (seq++));
        d.setName("S1D kampanya");
        d.setCampaignType("PERCENTAGE");
        d.setStartDate(LocalDateTime.now().minusDays(1));
        d.setEndDate(LocalDateTime.now().plusDays(30));
        d.setIsActive(true);
        d.setValidChannels(channels);
        d.setCouponCode(coupon);
        CampaignRewardDto r = new CampaignRewardDto();
        r.setDiscountRate(new BigDecimal(ratePct));
        d.setRewards(List.of(r));
        return campaignService.create(COMPANY, d);
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S1D-" + (seq++));
        p.setProductName("S1D Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("1000.00"));
        p.setPurchasePrice(new BigDecimal("1000.00"));
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }
}
