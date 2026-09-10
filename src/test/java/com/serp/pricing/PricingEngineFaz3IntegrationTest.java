package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PriceList;
import com.serp.domain.pricing.PriceListItem;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.PriceListStatus;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.pricing.PricingEnums.TierEvaluationScope;
import com.serp.domain.report.ExchangeRate;
import com.serp.repository.CategoryRepository;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.ExchangeRateRepository;
import com.serp.repository.PriceListItemRepository;
import com.serp.repository.PriceListRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.service.pricing.PricingEngine;
import com.serp.service.pricing.PricingResolutionException;
import com.serp.web.dto.pricing.PricingDtos.CalculateRequest;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 - Pricing Engine Core Resolver FAZ 3. Gerçek PostgreSQL,
 * {@code @Transactional} rollback. KAPSAM: base fiyat çözümleme, spesifiklik + priority,
 * AMBIGUOUS hatası, sınırsız iskonto zinciri (compound), miktar kademeleri (LINE/DOCUMENT),
 * birim dönüşümlü kademe, kur çevrimi, FOC/bedelsiz, manuel override, Validation Engine
 * (WARNING/BLOCKED), raw vs final yuvarlama, determinizm (RULE-003).
 */
@SpringBootTest
@Transactional
class PricingEngineFaz3IntegrationTest {

    private static final Long COMPANY = 1L;
    private static final LocalDate DATE = LocalDate.of(2026, 6, 15);

    @Autowired PricingEngine engine;
    @Autowired ProductRepository productRepository;
    @Autowired CategoryRepository categoryRepository;
    @Autowired PriceListRepository priceListRepository;
    @Autowired PriceListItemRepository priceListItemRepository;
    @Autowired CommercialAgreementRepository agreementRepository;
    @Autowired ExchangeRateRepository exchangeRateRepository;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired EntityManager em;

    private long seq = System.nanoTime() % 100000;

    // ── base price resolution ────────────────────────────────────────────────

    @Test
    void noAgreementNoList_fallsToProductCard() {
        Product p = product("1000.00", null);
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "5", null, "SALES", "CUSTOMER", 12345L));
        assertThat(r.getPriceSourceType()).isEqualTo("PRODUCT_CARD");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("1000.00");
        assertThat(r.getRawUnitPrice()).isEqualByComparingTo("1000");
        assertThat(r.getAdjustments()).isEmpty();
        assertThat(r.getValidationAction()).isEqualTo("ALLOWED");
    }

    @Test
    void defaultPriceList_quantityTierBoundaries() {
        Product p = product("1000.00", null);
        PriceList pl = defaultList(PriceType.SALES);
        item(pl.getId(), p.getId(), null, "1", "9", "1000.0000");
        item(pl.getId(), p.getId(), null, "10", "99", "950.0000");
        item(pl.getId(), p.getId(), null, "100", null, "880.0000");
        flush();

        assertThat(net(p, "1")).isEqualByComparingTo("1000.00");    // alt sınır
        assertThat(net(p, "9")).isEqualByComparingTo("1000.00");    // üst sınır (kademe 1)
        assertThat(net(p, "10")).isEqualByComparingTo("950.00");    // kademe 2 alt sınır
        assertThat(net(p, "99")).isEqualByComparingTo("950.00");
        assertThat(net(p, "100")).isEqualByComparingTo("880.00");   // sınırsız kademe
        assertThat(net(p, "5000")).isEqualByComparingTo("880.00");

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "50", null, "SALES", "CUSTOMER", 1L));
        assertThat(r.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(r.getPriceSourceId()).isEqualTo(pl.getId());
    }

    /** bkz. PROGRESS madde 158 F2 (spec §3 S1 - Tier Gap): kademe boşluğunda fiyat listesi
     * ATLANMAZ; qty'den küçük en yüksek min'li kademeye düşülür + "Kademe Boşluğu" uyarı rozeti.
     * Tüm kademelerin ÜSTÜNDE kalan miktar da aynı şekilde son (bounded) kademeye düşer. */
    @Test
    void tierGap_fallsBackToNearestLowerTier_withWarningBadge() {
        Product p = product("5000.00", null);
        PriceList pl = defaultList(PriceType.SALES);
        item(pl.getId(), p.getId(), null, "1", "10", "100.0000");   // Kademe 1
        item(pl.getId(), p.getId(), null, "20", "50", "80.0000");   // Kademe 2 (1 ile 2 arası BOŞLUK: 11..19)
        flush();

        // qty 15 -> boşlukta -> Kademe 1'e (1..10, 100 TL) düşer + uyarı
        LineResult gap = engine.calculate(COMPANY, line(p.getId(), "15", null, "SALES", "CUSTOMER", 1L));
        assertThat(gap.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(gap.getNetUnitPrice()).isEqualByComparingTo("100.00");
        assertThat(gap.getBadges()).anySatisfy(b -> assertThat(b.getText()).isEqualTo("Kademe Boşluğu"));
        assertThat(gap.getValidationMessages()).anyMatch(m -> m.contains("Kademe boşluğu"));

        // qty 999 -> tüm kademelerin üstünde -> en yüksek min'li kademe (20..50, 80 TL) + uyarı
        LineResult over = engine.calculate(COMPANY, line(p.getId(), "999", null, "SALES", "CUSTOMER", 1L));
        assertThat(over.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(over.getNetUnitPrice()).isEqualByComparingTo("80.00");
        assertThat(over.getBadges()).anySatisfy(b -> assertThat(b.getText()).isEqualTo("Kademe Boşluğu"));

        // qty 5 -> Kademe 1 içinde -> uyarı YOK
        LineResult exact = engine.calculate(COMPANY, line(p.getId(), "5", null, "SALES", "CUSTOMER", 1L));
        assertThat(exact.getNetUnitPrice()).isEqualByComparingTo("100.00");
        assertThat(exact.getBadges()).noneSatisfy(b -> assertThat(b.getText()).isEqualTo("Kademe Boşluğu"));
    }

    /** Miktar EN DÜŞÜK kademenin bile altındaysa (hiç kademe min &le; qty değil) fiyat listesi
     * gerçekten atlanır - cascade ürün kartına düşer (mevcut davranış korunur). */
    @Test
    void belowLowestTier_stillFallsThroughToProductCard() {
        Product p = product("5000.00", null);
        PriceList pl = defaultList(PriceType.SALES);
        item(pl.getId(), p.getId(), null, "10", "50", "80.0000");
        flush();
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "3", null, "SALES", "CUSTOMER", 1L));
        assertThat(r.getPriceSourceType()).isEqualTo("PRODUCT_CARD");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("5000.00");
    }

    @Test
    void priceListItem_inSecondaryUnit_normalizedToBase_andTierConvertedToBase() {
        // ürün: ana ADET, ikincil KOLI = 12 ADET. Liste satırı KOLİ biriminde fiyatlı.
        Product p = product("1000.00", "12");
        PriceList pl = defaultList(PriceType.SALES);
        PriceListItem it = item(pl.getId(), p.getId(), "KOLI", "10", null, "9600.0000"); // 10 KOLİ+ => 9600 TL/KOLİ
        flush();

        // 120 ADET = 10 KOLİ  -> kademe eşleşir; birim fiyat 9600/12 = 800 TL/ADET
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "120", "ADET", "SALES", "CUSTOMER", 1L));
        assertThat(r.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("800.00");

        // 11 ADET < 120 ADET (10 KOLİ) -> kademe eşleşmez -> ürün kartına düşer
        LineResult r2 = engine.calculate(COMPANY, line(p.getId(), "11", "ADET", "SALES", "CUSTOMER", 1L));
        assertThat(r2.getPriceSourceType()).isEqualTo("PRODUCT_CARD");
        assertThat(it.getUnit()).isEqualTo("KOLI");
    }

    // ── agreement rules: FIXED_PRICE / discount chain ───────────────────────

    @Test
    void agreementFixedPrice_overridesPriceList() {
        Product p = product("1000.00", null);
        PriceList pl = defaultList(PriceType.SALES);
        item(pl.getId(), p.getId(), null, "1", null, "950.0000");
        CommercialAgreement a = agreement("AGR-F3-FIX", AgreementPartyType.CUSTOMER, 500L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "777.00", 1));
        agreementRepository.save(a);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "3", null, "SALES", "CUSTOMER", 500L));
        assertThat(r.getPriceSourceType()).isEqualTo("COMMERCIAL_AGREEMENT");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("777.00");
        assertThat(r.getAgreementId()).isEqualTo(a.getId());
        assertThat(r.getAgreementVersion()).isEqualTo(1);
    }

    @Test
    void discountChain_isCompound_notAdditive_specExample() {
        // spec §4.3: 1000 * (1-0.10) * (1-0.05) = 855
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement("AGR-F3-CHAIN", AgreementPartyType.CUSTOMER, 501L, 100);
        a.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.DISCOUNT_PERCENT, "10", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "5", 2));
        agreementRepository.save(a);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 501L));
        assertThat(r.getBaseUnitPrice()).isEqualByComparingTo("1000");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("855.00");
        assertThat(r.getAdjustments()).hasSize(2);
        assertThat(r.getAdjustments().get(0).getRate()).isEqualByComparingTo("10");
        assertThat(r.getAdjustments().get(0).getAmount()).isEqualByComparingTo("100.000000");
        assertThat(r.getAdjustments().get(1).getRate()).isEqualByComparingTo("5");
        assertThat(r.getAdjustments().get(1).getAmount()).isEqualByComparingTo("45.000000"); // 900 * 5%
        assertThat(r.getAdjustments().get(1).getOrder()).isEqualTo(2);
    }

    @Test
    void discountAmount_perUnit_floorsAtZero() {
        Product p = product("100.00", null);
        CommercialAgreement a = agreement("AGR-F3-AMT", AgreementPartyType.CUSTOMER, 502L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_AMOUNT, "30.00", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_AMOUNT, "999.00", 2)); // net'i sıfıra çeker
        agreementRepository.save(a);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 502L));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("0.00");
        assertThat(r.getAdjustments().get(0).getAmount()).isEqualByComparingTo("30.000000");
        assertThat(r.getAdjustments().get(1).getAmount()).isEqualByComparingTo("70.000000"); // yalnızca kalan 70 düşülür
    }

    // ── quantity tiers ─────────────────────────────────────────────────────

    @Test
    void quantityTier_lineLevel_appliesOnlyInRange() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement("AGR-F3-TIERL", AgreementPartyType.CUSTOMER, 503L, 100);
        CommercialAgreementRule tier = rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.QUANTITY_TIER, "10", 1);
        tier.setMinimumQuantity(new BigDecimal("100"));
        tier.setTierEvaluationScope(TierEvaluationScope.LINE_LEVEL);
        a.addRule(tier);
        agreementRepository.save(a);
        flush();

        assertThat(netFor(p, "99", 503L)).isEqualByComparingTo("1000.00");   // kademe altı
        assertThat(netFor(p, "100", 503L)).isEqualByComparingTo("900.00");   // kademe sınırında
        assertThat(netFor(p, "250", 503L)).isEqualByComparingTo("900.00");
    }

    @Test
    void quantityTier_documentLevel_usesSumAcrossLinesForSameProduct() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement("AGR-F3-TIERD", AgreementPartyType.CUSTOMER, 504L, 100);
        CommercialAgreementRule tier = rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.QUANTITY_TIER, "10", 1);
        tier.setMinimumQuantity(new BigDecimal("100"));
        tier.setTierEvaluationScope(TierEvaluationScope.DOCUMENT_LEVEL);
        a.addRule(tier);
        agreementRepository.save(a);
        flush();

        CalculateRequest req = new CalculateRequest();
        req.getLines().add(line("L1", p.getId(), "60", null, "SALES", "CUSTOMER", 504L));
        req.getLines().add(line("L2", p.getId(), "60", null, "SALES", "CUSTOMER", 504L));
        var resp = engine.calculateBatch(COMPANY, req);
        // toplam 120 >= 100 -> HER İKİ satıra da %10 uygulanır
        assertThat(resp.getLines()).hasSize(2);
        assertThat(resp.getLines().get(0).getNetUnitPrice()).isEqualByComparingTo("900.00");
        assertThat(resp.getLines().get(1).getNetUnitPrice()).isEqualByComparingTo("900.00");

        // tek satır 60 (doc toplam da 60 < 100) -> uygulanmaz
        assertThat(netFor(p, "60", 504L)).isEqualByComparingTo("1000.00");
        // tek satır 100 -> doc toplam 100 >= 100 -> uygulanır
        assertThat(netFor(p, "100", 504L)).isEqualByComparingTo("900.00");
    }

    @Test
    void quantityTier_withSecondaryUnit_specKoliExample() {
        // 1 KOLİ = 12 ADET; kural "100 KOLİ ve üzeri %10", miktarı KOLİ cinsinden min=100
        Product p = product("1000.00", "12");
        CommercialAgreement a = agreement("AGR-F3-KOLI", AgreementPartyType.CUSTOMER, 505L, 100);
        CommercialAgreementRule tier = rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.QUANTITY_TIER, "10", 1);
        tier.setMinimumQuantity(new BigDecimal("1200")); // 100 KOLİ = 1200 ADET (temel birim)
        a.addRule(tier);
        agreementRepository.save(a);
        flush();

        // faturaya 1200 ADET girildi -> temel birim 1200 -> kademe uygulanır
        assertThat(engine.calculate(COMPANY, line(p.getId(), "1200", "ADET", "SALES", "CUSTOMER", 505L)).getNetUnitPrice())
                .isEqualByComparingTo("900.00");
        // 100 KOLİ girildi -> temel birim 1200 -> yine uygulanır
        assertThat(engine.calculate(COMPANY, line(p.getId(), "100", "KOLI", "SALES", "CUSTOMER", 505L)).getNetUnitPrice())
                .isEqualByComparingTo("900.00");
        // 1199 ADET -> uygulanmaz
        assertThat(engine.calculate(COMPANY, line(p.getId(), "1199", "ADET", "SALES", "CUSTOMER", 505L)).getNetUnitPrice())
                .isEqualByComparingTo("1000.00");
    }

    // ── deterministic resolution / specificity / AMBIGUOUS ─────────────────

    @Test
    void specificity_productFixedPrice_beatsCategoryFixedPrice_evenWithLowerPriority() {
        Category cat = category("F3-CAT-SPEC");
        Product p = product("1000.00", null);
        p.setCategoryId(cat.getId());
        productRepository.save(p);

        CommercialAgreement a = agreement("AGR-F3-SPEC", AgreementPartyType.CUSTOMER, 506L, 100);
        CommercialAgreementRule catRule = rule(RuleScopeType.CATEGORY, cat.getId(), PricingRuleType.FIXED_PRICE, "800.00", 1);
        CommercialAgreementRule prodRule = rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "700.00", 2);
        a.addRule(catRule);
        a.addRule(prodRule);
        agreementRepository.save(a);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 506L));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("700.00"); // PRODUCT spesifik kazanır
        assertThat(r.getPriceRuleId()).isEqualTo(prodRule.getId());
    }

    @Test
    void specificity_productGroupSubtree_beatsCategoryExact() {
        Category parent = category("F3-PARENT");
        Category child = category("F3-CHILD");
        child.setParentId(parent.getId());
        child.setPath(parent.getPath() + child.getId() + "/");
        categoryRepository.save(child);
        Product p = product("1000.00", null);
        p.setCategoryId(child.getId());
        productRepository.save(p);

        CommercialAgreement a = agreement("AGR-F3-GRP", AgreementPartyType.CUSTOMER, 507L, 100);
        a.addRule(rule(RuleScopeType.CATEGORY, child.getId(), PricingRuleType.FIXED_PRICE, "900.00", 1));      // spesiflik 2
        a.addRule(rule(RuleScopeType.PRODUCT_GROUP, parent.getId(), PricingRuleType.FIXED_PRICE, "850.00", 2)); // spesiflik 3
        agreementRepository.save(a);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 507L));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("850.00");
    }

    @Test
    void ambiguousPricingRule_sameSpecificitySamePriority_twoFixedPrices_throws() {
        Product p = product("1000.00", null);
        CommercialAgreement a1 = agreement("AGR-F3-AMB1", AgreementPartyType.CUSTOMER, 508L, 100);
        a1.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "700.00", 1));
        CommercialAgreement a2 = agreement("AGR-F3-AMB2", AgreementPartyType.CUSTOMER, 508L, 100);
        a2.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "650.00", 1));
        agreementRepository.save(a1);
        agreementRepository.save(a2);
        flush();

        assertThatThrownBy(() -> engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 508L)))
                .isInstanceOf(PricingResolutionException.class)
                .satisfies(e -> assertThat(((PricingResolutionException) e).getCode())
                        .isEqualTo(PricingResolutionException.Code.AMBIGUOUS_PRICING_RULE));
    }

    @Test
    void priorityTieBreak_higherPriorityAgreementWins_noAmbiguity() {
        Product p = product("1000.00", null);
        CommercialAgreement lo = agreement("AGR-F3-PLO", AgreementPartyType.CUSTOMER, 509L, 50);
        lo.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "700.00", 1));
        CommercialAgreement hi = agreement("AGR-F3-PHI", AgreementPartyType.CUSTOMER, 509L, 900);
        hi.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "620.00", 1));
        agreementRepository.save(lo);
        agreementRepository.save(hi);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 509L));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("620.00");
        assertThat(r.getAgreementId()).isEqualTo(hi.getId());
    }

    @Test
    void determinism_sameInputProducesIdenticalOutput() {
        Product p = product("1234.5678", null);
        CommercialAgreement a = agreement("AGR-F3-DET", AgreementPartyType.CUSTOMER, 510L, 100);
        a.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.DISCOUNT_PERCENT, "13.37", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "7.5", 2));
        agreementRepository.save(a);
        flush();

        LineInput in = line(p.getId(), "17", null, "SALES", "CUSTOMER", 510L);
        LineResult r1 = engine.calculate(COMPANY, in);
        LineResult r2 = engine.calculate(COMPANY, in);
        assertThat(r1.getRawUnitPrice()).isEqualByComparingTo(r2.getRawUnitPrice());
        assertThat(r1.getNetUnitPrice()).isEqualByComparingTo(r2.getNetUnitPrice());
        assertThat(r1.getAdjustments()).hasSameSizeAs(r2.getAdjustments());
    }

    // ── FOC / manual override / party mismatch / expiry ────────────────────

    @Test
    void promotionalFree_setsZero_andBypassesValidation() {
        Product p = product("1000.00", null);
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.save(p);
        CommercialAgreement a = agreement("AGR-F3-FOC", AgreementPartyType.CUSTOMER, 511L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.PROMOTIONAL_FREE, "0", 1));
        agreementRepository.save(a);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 511L));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("0");
        assertThat(r.getValidationAction()).isEqualTo("ALLOWED"); // min fiyat by-pass
        assertThat(r.getBadges()).anySatisfy(b -> assertThat(b.getText()).isEqualTo("Bedelsiz"));
    }

    @Test
    void isFreeOfChargeFlag_setsZero_bypassesValidation() {
        Product p = product("1000.00", null);
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.save(p);
        flush();
        LineInput in = line(p.getId(), "2", null, "SALES", "CUSTOMER", 512L);
        in.setIsFreeOfCharge(true);
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("0");
        assertThat(r.getValidationAction()).isEqualTo("ALLOWED");
    }

    @Test
    void manualOverride_setsSource_andStillValidates() {
        Product p = product("1000.00", null);
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.save(p);
        flush();
        LineInput in = line(p.getId(), "1", null, "SALES", "CUSTOMER", 513L);
        in.setManualUnitPrice(new BigDecimal("800.00"));
        in.setOverrideReason("Yönetici onayı");
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getPriceSourceType()).isEqualTo("MANUAL_OVERRIDE");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("800.00");
        assertThat(r.getValidationAction()).isEqualTo("WARNING"); // 800 < 900 min
        assertThat(r.getValidationMessages()).isNotEmpty();
    }

    @Test
    void salesDocument_ignoresSupplierAgreement() {
        Product p = product("1000.00", null);
        CommercialAgreement supp = agreement("AGR-F3-SUP", AgreementPartyType.SUPPLIER, 514L, 100);
        supp.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "1.00", 1));
        agreementRepository.save(supp);
        flush();
        // SALES + CUSTOMER 514 -> tedarikçi sözleşmesi dikkate alınmaz
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 514L));
        assertThat(r.getPriceSourceType()).isEqualTo("PRODUCT_CARD");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("1000.00");
    }

    @Test
    void expiredAgreement_byDate_isNotApplied() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement("AGR-F3-EXP", AgreementPartyType.CUSTOMER, 515L, 100);
        a.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        a.setValidTo(LocalDateTime.of(2020, 12, 31, 0, 0)); // DATE (2026) aralık dışı
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "1.00", 1));
        agreementRepository.save(a);
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("1000.00");
    }

    // ── currency ───────────────────────────────────────────────────────────

    @Test
    void currency_agreementFixedPriceInUsd_convertedToTry() {
        seedRate("USD", DATE, "40.00");
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement("AGR-F3-USD", AgreementPartyType.CUSTOMER, 516L, 100);
        a.setCurrency("USD");
        CommercialAgreementRule fx = rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "25.00", 1);
        fx.setCurrency("USD");
        a.addRule(fx);
        agreementRepository.save(a);
        flush();

        LineInput in = line(p.getId(), "1", null, "SALES", "CUSTOMER", 516L);
        in.setTargetCurrency("TRY");
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getCurrency()).isEqualTo("TRY");
        assertThat(r.getExchangeRate()).isEqualByComparingTo("40");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("1000.00"); // 25 USD * 40
    }

    /** bkz. PROGRESS madde 158 F3 (spec §3 S3) - fiyat listesi sabit kur kilidi: EUR liste, TRY
     * belge. {@code fixed_exchange_rate} doluysa günlük TCMB kuru YERİNE kilitli kur uygulanır. */
    @Test
    void priceList_fixedExchangeRateLock_overridesDailyRate() {
        seedRate("EUR", DATE, "35.00"); // günlük kur 35
        Product p = product("9999.00", null);
        PriceList pl = defaultList(PriceType.SALES);
        pl.setCurrency("EUR");
        pl.setFixedExchangeRate(new BigDecimal("45.000000")); // KİLİTLİ kur 45
        priceListRepository.save(pl);
        PriceListItem it = item(pl.getId(), p.getId(), null, "1", null, "25.0000");
        it.setCurrency("EUR");
        priceListItemRepository.save(it);
        flush();

        LineInput in = line(p.getId(), "1", null, "SALES", "CUSTOMER", 1L);
        in.setTargetCurrency("TRY");
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(r.getExchangeRate()).isEqualByComparingTo("45");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("1125.00"); // 25 EUR × 45 (kilitli)
    }

    /** Sabit kur YOKSA günlük TCMB kuru kullanılır (mevcut davranış korunur). */
    @Test
    void priceList_noFixedRate_usesDailyRate() {
        seedRate("EUR", DATE, "35.00");
        Product p = product("9999.00", null);
        PriceList pl = defaultList(PriceType.SALES);
        pl.setCurrency("EUR");
        priceListRepository.save(pl);
        PriceListItem it = item(pl.getId(), p.getId(), null, "1", null, "25.0000");
        it.setCurrency("EUR");
        priceListItemRepository.save(it);
        flush();

        LineInput in = line(p.getId(), "1", null, "SALES", "CUSTOMER", 1L);
        in.setTargetCurrency("TRY");
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getExchangeRate()).isEqualByComparingTo("35");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("875.00"); // 25 EUR × 35 (günlük)
    }

    /** bkz. PROGRESS madde 158 F4 (spec §3 S6) - KDV DAHİL fiyat listesi: engine iç hesaba
     * girmeden önce {@code fiyat / (1 + kdvOranı/100)} ile KDV HARİÇ'e normalize eder. */
    @Test
    void priceList_vatIncluded_normalizedToVatExcluded() {
        Product p = product("9999.00", null);
        p.setSalesVatRate(new BigDecimal("20"));
        productRepository.save(p);
        PriceList pl = defaultList(PriceType.SALES);
        pl.setVatIncluded(true);
        priceListRepository.save(pl);
        item(pl.getId(), p.getId(), null, "1", null, "120.0000"); // KDV DAHİL 120
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 1L));
        assertThat(r.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("100.00"); // 120 / 1.20
    }

    /** KDV DAHİL sözleşme FIXED_PRICE değeri de normalize edilir; iskonto yüzdeleri değişmez. */
    @Test
    void agreement_vatIncludedFixedPrice_normalized_thenDiscountApplied() {
        Product p = product("9999.00", null);
        p.setSalesVatRate(new BigDecimal("10"));
        productRepository.save(p);
        CommercialAgreement a = agreement("AGR-F4-VATINC", AgreementPartyType.CUSTOMER, 540L, 100);
        a.setVatIncluded(true);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "110.0000", 1)); // KDV DAHİL
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "10", 2));
        agreementRepository.save(a);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 540L));
        // 110 / 1.10 = 100 (KDV hariç) -> %10 iskonto -> 90
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("90.00");
    }

    /** Varsayılan (vat_included = false) davranış: normalizasyon YOK (mevcut testler korunur). */
    @Test
    void priceList_vatExcludedDefault_noNormalization() {
        Product p = product("9999.00", null);
        p.setSalesVatRate(new BigDecimal("20"));
        productRepository.save(p);
        PriceList pl = defaultList(PriceType.SALES);
        priceListRepository.save(pl);
        item(pl.getId(), p.getId(), null, "1", null, "120.0000");
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("120.00");
    }

    /** bkz. PROGRESS madde 158 F5 (spec §3 S7) - BUGÜN tarihli belgede geçerlilik penceresi
     * GERÇEK zaman damgasıyla kıyaslanır: gün içinde 2 saat önce dolan liste UYGULANMAZ. */
    @Test
    void priceList_expiredEarlierToday_notAppliedForTodayDocument() {
        Product p = product("777.00", null);
        PriceList pl = defaultList(PriceType.SALES);
        pl.setValidFrom(LocalDate.now().minusDays(5).atStartOfDay());
        pl.setValidTo(LocalDateTime.now().minusHours(2)); // bugün, 2 saat önce doldu
        priceListRepository.save(pl);
        item(pl.getId(), p.getId(), null, "1", null, "50.0000");
        flush();

        LineInput in = line(p.getId(), "1", null, "SALES", "CUSTOMER", 1L);
        in.setDocumentDate(LocalDate.now());
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getPriceSourceType()).isEqualTo("PRODUCT_CARD");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("777.00");
    }

    /** Aynı gün ama daha SONRA dolacak liste bugünkü belgeye hâlâ uygulanır. */
    @Test
    void priceList_expiresLaterToday_stillAppliedForTodayDocument() {
        Product p = product("777.00", null);
        PriceList pl = defaultList(PriceType.SALES);
        pl.setValidFrom(LocalDate.now().minusDays(5).atStartOfDay());
        pl.setValidTo(LocalDateTime.now().plusHours(2));
        priceListRepository.save(pl);
        item(pl.getId(), p.getId(), null, "1", null, "50.0000");
        flush();

        LineInput in = line(p.getId(), "1", null, "SALES", "CUSTOMER", 1L);
        in.setDocumentDate(LocalDate.now());
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("50.00");
    }

    /** bkz. PROGRESS madde 158 F6 (spec §3 S9) - fiyat listesi FOC kalemi: net 0 + "Bedelsiz"
     * rozeti + min-fiyat/marj doğrulaması by-pass. */
    @Test
    void priceList_focItem_isFreeAndBypassesValidation() {
        Product p = product("1000.00", null);
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.save(p);
        PriceList pl = defaultList(PriceType.SALES);
        priceListRepository.save(pl);
        PriceListItem it = item(pl.getId(), p.getId(), null, "1", null, "0.0000");
        it.setIsFoc(true);
        priceListItemRepository.save(it);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 1L));
        assertThat(r.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("0");
        assertThat(r.getValidationAction()).isEqualTo("ALLOWED");
        assertThat(r.getBadges()).anySatisfy(b -> assertThat(b.getText()).isEqualTo("Bedelsiz"));
    }

    // ── validation actions (parametric) ────────────────────────────────────

    @Test
    void validation_minPrice_blockedAction_setsBLOCKED() {
        setParam("PRICING_MIN_PRICE_ACTION", "BLOCKED");
        Product p = product("1000.00", null);
        p.setMinimumSalePrice(new BigDecimal("950.0000"));
        productRepository.save(p);
        CommercialAgreement a = agreement("AGR-F3-BLK", AgreementPartyType.CUSTOMER, 517L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "900.00", 1));
        agreementRepository.save(a);
        flush();

        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 517L));
        assertThat(r.getValidationAction()).isEqualTo("BLOCKED");
        assertThat(r.getValidationMessages()).isNotEmpty();
        assertThat(r.getBadges()).anySatisfy(b -> assertThat(b.getText()).isEqualTo("Engellendi"));
    }

    @Test
    void validation_margin_warningByDefault() {
        Product p = product("1000.00", null);
        p.setPurchasePrice(new BigDecimal("900.00")); // maliyet
        p.setMinimumMarginPercent(new BigDecimal("20")); // %20 marj bekleniyor
        productRepository.save(p);
        CommercialAgreement a = agreement("AGR-F3-MRG", AgreementPartyType.CUSTOMER, 518L, 100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "1000.00", 1));
        agreementRepository.save(a);
        flush();
        // marj = (1000-900)/900 = %11.1 < %20 -> WARNING
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 518L));
        assertThat(r.getValidationAction()).isEqualTo("WARNING");
        assertThat(r.getValidationMessages().toString()).contains("marj");
    }

    // ── rounding: raw vs final ─────────────────────────────────────────────

    @Test
    void rounding_rawIsUnrounded_finalIsParametricScale2() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement("AGR-F3-RND", AgreementPartyType.CUSTOMER, 519L, 100);
        // FIXED_PRICE 100.0000 sonra %33.3333 iskonto -> 100 * (1 - 0.333333) = 66.6667
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "100.0000", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "33.3333", 2));
        agreementRepository.save(a);
        flush();
        LineResult r = engine.calculate(COMPANY, line(p.getId(), "1", null, "SALES", "CUSTOMER", 519L));
        assertThat(r.getRawUnitPrice()).isEqualByComparingTo("66.666700"); // yuvarlanmamış (4+ ondalık)
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("66.67");     // parametrik yuvarlama (scale 2)
        assertThat(r.getNetUnitPrice().scale()).isEqualTo(2);
        assertThat(r.getRawUnitPrice()).isNotEqualByComparingTo(r.getNetUnitPrice()); // raw != final
    }

    // ── helpers ────────────────────────────────────────────────────────────

    private BigDecimal net(Product p, String qty) {
        return engine.calculate(COMPANY, line(p.getId(), qty, null, "SALES", "CUSTOMER", 1L)).getNetUnitPrice();
    }

    private BigDecimal netFor(Product p, String qty, Long partyId) {
        return engine.calculate(COMPANY, line(p.getId(), qty, null, "SALES", "CUSTOMER", partyId)).getNetUnitPrice();
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private LineInput line(Long productId, String qty, String unit, String priceType, String partyType, Long partyId) {
        return line("L", productId, qty, unit, priceType, partyType, partyId);
    }

    private LineInput line(String ref, Long productId, String qty, String unit, String priceType, String partyType, Long partyId) {
        LineInput l = new LineInput();
        l.setLineRef(ref);
        l.setProductId(productId);
        l.setQuantity(new BigDecimal(qty));
        l.setUnit(unit);
        l.setPriceType(priceType);
        l.setPartyType(partyType);
        l.setPartyId(partyId);
        l.setDocumentDate(DATE);
        return l;
    }

    private Product product(String salesPrice, String secondaryMultiplier) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("F3-P-" + (seq++));
        p.setProductName("F3 Test Product");
        p.setUnit("ADET");
        if (secondaryMultiplier != null) {
            p.setSecondaryUnit("KOLI");
            p.setSecondaryUnitMultiplier(new BigDecimal(secondaryMultiplier));
        }
        p.setSalesPrice(new BigDecimal(salesPrice));
        p.setPurchasePrice(new BigDecimal(salesPrice));
        p.setCurrentStock(BigDecimal.ZERO);
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private Category category(String name) {
        Category c = new Category();
        c.setCompanyId(COMPANY);
        c.setName(name + "-" + (seq++));
        c.setStatus(true);
        Category saved = categoryRepository.save(c);
        saved.setPath("/" + saved.getId() + "/");
        return categoryRepository.save(saved);
    }

    private PriceList defaultList(PriceType type) {
        // ux_price_lists_company_type_default kısmi-benzersiz indeksi: şirket+tip başına tek
        // varsayılan. Paylaşımlı DB'de UI'dan eklenmiş bir varsayılan olabilir; @Transactional
        // testi için geçici olarak düşürülür (test sonunda rollback ile geri gelir).
        em.createNativeQuery("UPDATE price_lists SET is_default = false WHERE company_id = :c "
                        + "AND price_type = :t AND is_default = true")
                .setParameter("c", COMPANY)
                .setParameter("t", type.name())
                .executeUpdate();
        PriceList pl = new PriceList();
        pl.setCompanyId(COMPANY);
        pl.setCode("F3-PL-" + (seq++));
        pl.setName("F3 Default List");
        pl.setPriceType(type);
        pl.setStatus(PriceListStatus.ACTIVE);
        pl.setIsDefault(true);
        pl.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        pl.setValidTo(LocalDateTime.of(2030, 1, 1, 0, 0));
        return priceListRepository.save(pl);
    }

    private PriceListItem item(Long listId, Long productId, String unit, String minQ, String maxQ, String price) {
        PriceListItem i = new PriceListItem();
        i.setPriceListId(listId);
        i.setProductId(productId);
        i.setUnit(unit);
        i.setMinimumQuantity(new BigDecimal(minQ));
        i.setMaximumQuantity(maxQ == null ? null : new BigDecimal(maxQ));
        i.setUnitPrice(new BigDecimal(price));
        i.setCurrency("TRY");
        return priceListItemRepository.save(i);
    }

    private CommercialAgreement agreement(String no, AgreementPartyType pt, Long partyId, int priority) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(COMPANY);
        a.setAgreementNo(no + "-" + (seq++));
        a.setVersion(1);
        a.setPartyType(pt);
        a.setPartyId(partyId);
        a.setCurrency("TRY");
        a.setPriority(priority);
        a.setStatus(AgreementStatus.ACTIVE);
        a.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        a.setValidTo(LocalDateTime.of(2030, 1, 1, 0, 0));
        return a;
    }

    private CommercialAgreementRule rule(RuleScopeType scope, Long scopeId, PricingRuleType type, String value, int order) {
        CommercialAgreementRule r = new CommercialAgreementRule();
        r.setScopeType(scope);
        r.setScopeId(scopeId);
        r.setRuleType(type);
        r.setValue(new BigDecimal(value));
        r.setCalculationOrder(order);
        r.setIsActive(true);
        r.setMinimumQuantity(BigDecimal.ZERO);
        return r;
    }

    private void seedRate(String code, LocalDate date, String rate) {
        ExchangeRate r = new ExchangeRate();
        r.setCurrencyCode(code);
        r.setRateDate(date);
        r.setSellingRate(new BigDecimal(rate));
        exchangeRateRepository.saveAndFlush(r);
    }

    private void setParam(String key, String value) {
        SystemParameter sp = systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).orElseGet(() -> {
            SystemParameter n = new SystemParameter();
            n.setCompanyId(COMPANY);
            n.setParamKey(key);
            n.setModule("SYSTEM");
            n.setDataType(ParameterDataType.STRING);
            return n;
        });
        sp.setParamValue(value);
        systemParameterRepository.saveAndFlush(sp);
    }
}
