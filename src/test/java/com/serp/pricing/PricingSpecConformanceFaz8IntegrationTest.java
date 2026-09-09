package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.serp.service.pricing.PricingResolutionException;
import com.serp.service.pricing.UnitConversionException;
import com.serp.service.pricing.PricingEngine;
import com.serp.web.dto.pricing.PricingDtos.CalculateRequest;
import com.serp.web.dto.pricing.PricingDtos.CalculateResponse;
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
 * bkz. PROGRESS madde 126 FAZ 8 - spec §10 "Test Suite" konsolidasyonu. Pricing & Contract
 * Engine'in KESIN KURALLAR (RULE-001..007) ve §4 çözümleme algoritması uçtan uca uyum
 * senaryoları - TEK okunabilir dosya. FAZ 1-7'nin dağınık testlerine EK, kural-bazlı
 * numaralandırılmış senaryolar.
 *
 * <p>Gerçek PostgreSQL, {@code @Transactional} rollback. Mock/dummy YOK - her senaryo gerçek
 * DB ilişkileri + gerçek assertion'lar.
 */
@SpringBootTest
@Transactional
class PricingSpecConformanceFaz8IntegrationTest {

    private static final Long COMPANY = 1L;
    private static final Long PARTY = 4242L;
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

    private final ObjectMapper om = new ObjectMapper();
    private long seq = System.nanoTime() % 100000;

    // ═══ RULE-001: Pricing Engine = fiyatın TEK NİHAİ OTORİTESİ ═══════════════

    @Test
    void s01_rule001_engineResolvesPrice_clientInputIrrelevant() {
        Product p = product("1000.00", null);
        agreementWith(p, PricingRuleType.FIXED_PRICE, "640.00", RuleScopeType.PRODUCT, null, 1);
        flush();
        // istemci "9999" gönderse bile engine kendi çözdüğü fiyatı döner (manualUnitPrice YOK).
        assertThat(net(p, "1")).isEqualByComparingTo("640.00");
    }

    @Test
    void s02_rule001_batchEndpoint_isSoleSourceOfNetPrice() {
        Product p = product("500.00", null);
        flush();
        CalculateRequest req = new CalculateRequest();
        req.getLines().add(line("A", p.getId(), "3"));
        CalculateResponse resp = engine.calculateBatch(COMPANY, req);
        assertThat(resp.getLines()).hasSize(1);
        assertThat(resp.getLines().get(0).getNetUnitPrice()).isEqualByComparingTo("500.00");
        assertThat(resp.getLines().get(0).getPriceSourceType()).isEqualTo("PRODUCT_CARD");
    }

    // ═══ RULE-003: Deterministik ═════════════════════════════════════════════

    @Test
    void s03_rule003_repeatedCalls_identicalOutput_50x() {
        Product p = product("1234.5678", null);
        CommercialAgreement a = agreement(90);
        a.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.DISCOUNT_PERCENT, "11.11", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "6.5", 2));
        agreementRepository.save(a);
        flush();
        LineInput in = line("A", p.getId(), "13");
        BigDecimal first = engine.calculate(COMPANY, in).getRawUnitPrice();
        for (int i = 0; i < 49; i++) {
            assertThat(engine.calculate(COMPANY, in).getRawUnitPrice()).isEqualByComparingTo(first);
        }
    }

    @Test
    void s04_rule003_snapshotDeterministic_ignoringTimestamp() throws Exception {
        Product p = product("800.00", null);
        agreementWith(p, PricingRuleType.DISCOUNT_PERCENT, "15", RuleScopeType.PRODUCT, null, 1);
        flush();
        LineInput in = line("A", p.getId(), "2");
        assertThat(stripTs(engine.calculate(COMPANY, in).getPricingSnapshot()))
                .isEqualTo(stripTs(engine.calculate(COMPANY, in).getPricingSnapshot()));
    }

    // ═══ §4 Çözümleme: Scope → Specificity → Priority ═══════════════════════

    @Test
    void s05_resolution_noRule_fallsToProductCard() {
        Product p = product("777.00", null);
        flush();
        LineResult r = engine.calculate(COMPANY, line("A", p.getId(), "1"));
        assertThat(r.getPriceSourceType()).isEqualTo("PRODUCT_CARD");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("777.00");
    }

    @Test
    void s06_resolution_priceListBeatsProductCard() {
        Product p = product("1000.00", null);
        PriceList pl = defaultList();
        item(pl.getId(), p.getId(), null, "1", null, "900.0000");
        flush();
        LineResult r = engine.calculate(COMPANY, line("A", p.getId(), "1"));
        assertThat(r.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("900.00");
    }

    @Test
    void s07_resolution_fixedPriceRuleBeatsPriceList() {
        Product p = product("1000.00", null);
        PriceList pl = defaultList();
        item(pl.getId(), p.getId(), null, "1", null, "900.0000");
        agreementWith(p, PricingRuleType.FIXED_PRICE, "820.00", RuleScopeType.PRODUCT, null, 1);
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("820.00");
    }

    @Test
    void s08_specificity_productBeatsCategoryBeatsAll() {
        Category cat = category("Elektronik");
        Product p = product("1000.00", null);
        p.setCategoryId(cat.getId());
        productRepository.save(p);
        CommercialAgreement a = agreement(100);
        a.addRule(rule(RuleScopeType.ALL_PRODUCTS, null, PricingRuleType.FIXED_PRICE, "900.00", 1));
        a.addRule(rule(RuleScopeType.CATEGORY, cat.getId(), PricingRuleType.FIXED_PRICE, "800.00", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "700.00", 1));
        agreementRepository.save(a);
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("700.00"); // en spesifik
    }

    @Test
    void s09_priorityTieBreak_higherPriorityAgreementWins() {
        Product p = product("1000.00", null);
        CommercialAgreement lo = agreement(10);
        lo.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "650.00", 1));
        CommercialAgreement hi = agreement(999);
        hi.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "610.00", 1));
        agreementRepository.save(lo);
        agreementRepository.save(hi);
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("610.00");
    }

    @Test
    void s10_ambiguous_sameSpecificitySamePriorityTwoFixedPrices_throws() {
        Product p = product("1000.00", null);
        CommercialAgreement a1 = agreement(100);
        a1.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "700.00", 1));
        CommercialAgreement a2 = agreement(100);
        a2.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "650.00", 1));
        agreementRepository.save(a1);
        agreementRepository.save(a2);
        flush();
        assertThatThrownBy(() -> net(p, "1"))
                .isInstanceOf(PricingResolutionException.class)
                .satisfies(e -> assertThat(((PricingResolutionException) e).getCode())
                        .isEqualTo(PricingResolutionException.Code.AMBIGUOUS_PRICING_RULE));
    }

    @Test
    void s11_expiredAgreement_ignored() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        a.setValidFrom(LocalDateTime.of(2019, 1, 1, 0, 0));
        a.setValidTo(LocalDateTime.of(2019, 12, 31, 0, 0));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "1.00", 1));
        agreementRepository.save(a);
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("1000.00");
    }

    @Test
    void s12_wrongPartyAgreement_ignored() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        a.setPartyId(999999L); // farklı cari
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "1.00", 1));
        agreementRepository.save(a);
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("1000.00");
    }

    // ═══ RULE-005: Sınırsız iskonto zinciri (compound) ══════════════════════

    @Test
    void s13_discountChain_singlePercent() {
        Product p = product("1000.00", null);
        agreementWith(p, PricingRuleType.DISCOUNT_PERCENT, "10", RuleScopeType.PRODUCT, null, 1);
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("900.00");
    }

    @Test
    void s14_discountChain_compoundTwoSteps_notAdditive() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "10", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "5", 2));
        agreementRepository.save(a);
        flush();
        // 1000 * 0.9 * 0.95 = 855 (spec §4 örneği) - toplamsal 850 DEĞİL
        assertThat(net(p, "1")).isEqualByComparingTo("855.00");
    }

    @Test
    void s15_discountChain_fiveSteps_unlimited() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        for (int i = 1; i <= 5; i++) {
            a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "10", i));
        }
        agreementRepository.save(a);
        flush();
        // 1000 * 0.9^5 = 590.49
        assertThat(net(p, "1")).isEqualByComparingTo("590.49");
        assertThat(engine.calculate(COMPANY, line("A", p.getId(), "1")).getAdjustments()).hasSize(5);
    }

    @Test
    void s16_discountChain_percentThenAmount_floorsAtZero() {
        Product p = product("100.00", null);
        CommercialAgreement a = agreement(100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "50", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_AMOUNT, "999.00", 2));
        agreementRepository.save(a);
        flush();
        assertThat(net(p, "1")).isEqualByComparingTo("0.00"); // sıfırın altına inmez
    }

    @Test
    void s17_discountChain_calculationOrderIsDeterministic() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_AMOUNT, "100.00", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "10", 2));
        agreementRepository.save(a);
        flush();
        // önce -100 => 900, sonra %10 => 810
        assertThat(net(p, "1")).isEqualByComparingTo("810.00");
    }

    // ═══ §4.2 Miktar kademeleri (LINE / DOCUMENT) ═══════════════════════════

    @Test
    void s18_quantityTier_lineLevel_boundaries() {
        Product p = product("1000.00", null);
        PriceList pl = defaultList();
        item(pl.getId(), p.getId(), null, "1", "9", "1000.0000");
        item(pl.getId(), p.getId(), null, "10", "99", "950.0000");
        item(pl.getId(), p.getId(), null, "100", null, "880.0000");
        flush();
        assertThat(net(p, "9")).isEqualByComparingTo("1000.00");
        assertThat(net(p, "10")).isEqualByComparingTo("950.00");
        assertThat(net(p, "99")).isEqualByComparingTo("950.00");
        assertThat(net(p, "100")).isEqualByComparingTo("880.00");
    }

    @Test
    void s19_quantityTier_documentLevel_aggregatesAcrossLines() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        CommercialAgreementRule tier = rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "20", 1);
        tier.setRuleType(PricingRuleType.QUANTITY_TIER);
        tier.setTierEvaluationScope(TierEvaluationScope.DOCUMENT_LEVEL);
        tier.setMinimumQuantity(new BigDecimal("10"));
        a.addRule(tier);
        agreementRepository.save(a);
        flush();
        // tek başına 6 + 6 = 12 >= 10 -> her iki satır da kademe iskontosunu alır
        CalculateRequest req = new CalculateRequest();
        req.getLines().add(line("L1", p.getId(), "6"));
        req.getLines().add(line("L2", p.getId(), "6"));
        CalculateResponse resp = engine.calculateBatch(COMPANY, req);
        assertThat(resp.getLines()).allSatisfy(l -> assertThat(l.getNetUnitPrice()).isEqualByComparingTo("800.00"));
    }

    // ═══ §2 Birim Dönüşümü ═════════════════════════════════════════════════

    @Test
    void s20_unitConversion_priceListInSecondaryUnit_normalizedToBase() {
        Product p = product("1000.00", "12"); // 1 KOLI = 12 ADET
        PriceList pl = defaultList();
        item(pl.getId(), p.getId(), "KOLI", "10", null, "9600.0000"); // 9600/KOLI
        flush();
        // 120 ADET = 10 KOLİ kademesi; 9600/12 = 800/ADET
        LineResult r = engine.calculate(COMPANY, line("A", p.getId(), "120"));
        assertThat(r.getPriceSourceType()).isEqualTo("PRICE_LIST");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("800.00");
    }

    @Test
    void s21_unitConversion_unknownUnit_throws() {
        Product p = product("1000.00", null);
        flush();
        LineInput in = line("A", p.getId(), "1");
        in.setUnit("PALET"); // tanımsız
        assertThatThrownBy(() -> engine.calculate(COMPANY, in)).isInstanceOf(UnitConversionException.class);
    }

    // ═══ §2 Kur çevrimi (RULE-004 - ExchangeRateService'e delege) ═══════════

    @Test
    void s22_currency_agreementUsdFixedPrice_convertedToTry() {
        seedRate("USD", "40.00");
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        a.setCurrency("USD");
        CommercialAgreementRule fx = rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "25.00", 1);
        fx.setCurrency("USD");
        a.addRule(fx);
        agreementRepository.save(a);
        flush();
        LineInput in = line("A", p.getId(), "1");
        in.setTargetCurrency("TRY");
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getExchangeRate()).isEqualByComparingTo("40");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("1000.00");
    }

    @Test
    void s23_currency_sameCurrency_identityRateOne() {
        Product p = product("500.00", null);
        flush();
        LineInput in = line("A", p.getId(), "1");
        in.setTargetCurrency("TRY");
        assertThat(engine.calculate(COMPANY, in).getExchangeRate()).isEqualByComparingTo("1");
    }

    // ═══ §6 Validation Engine ══════════════════════════════════════════════

    @Test
    void s24_validation_belowMinSalePrice_warningByDefault() {
        Product p = product("1000.00", null);
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.save(p);
        agreementWith(p, PricingRuleType.FIXED_PRICE, "850.00", RuleScopeType.PRODUCT, null, 1);
        flush();
        LineResult r = engine.calculate(COMPANY, line("A", p.getId(), "1"));
        assertThat(r.getValidationAction()).isEqualTo("WARNING");
        assertThat(r.getValidationMessages()).isNotEmpty();
    }

    @Test
    void s25_validation_belowMin_blockedWhenParamSaysSo() {
        setParam("PRICING_MIN_PRICE_ACTION", "BLOCKED");
        Product p = product("1000.00", null);
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.save(p);
        agreementWith(p, PricingRuleType.FIXED_PRICE, "850.00", RuleScopeType.PRODUCT, null, 1);
        flush();
        assertThat(engine.calculate(COMPANY, line("A", p.getId(), "1")).getValidationAction()).isEqualTo("BLOCKED");
    }

    @Test
    void s26_validation_freeOfCharge_bypassesMinPrice() {
        Product p = product("1000.00", null);
        p.setMinimumSalePrice(new BigDecimal("900.0000"));
        productRepository.save(p);
        flush();
        LineInput in = line("A", p.getId(), "1");
        in.setIsFreeOfCharge(true);
        LineResult r = engine.calculate(COMPANY, in);
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("0");
        assertThat(r.getValidationAction()).isEqualTo("ALLOWED");
    }

    @Test
    void s27_validation_marginBelowThreshold_warning() {
        Product p = product("1000.00", null);
        p.setPurchasePrice(new BigDecimal("950.00"));
        p.setMinimumMarginPercent(new BigDecimal("20"));
        productRepository.save(p);
        agreementWith(p, PricingRuleType.FIXED_PRICE, "1000.00", RuleScopeType.PRODUCT, null, 1);
        flush();
        assertThat(engine.calculate(COMPANY, line("A", p.getId(), "1")).getValidationAction()).isEqualTo("WARNING");
    }

    // ═══ §4.3 raw vs final yuvarlama + §5 snapshot ═════════════════════════

    @Test
    void s28_rounding_rawUnroundedFinalParametric() {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "100.0000", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "33.3333", 2));
        agreementRepository.save(a);
        flush();
        LineResult r = engine.calculate(COMPANY, line("A", p.getId(), "1"));
        assertThat(r.getRawUnitPrice()).isEqualByComparingTo("66.666700");
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("66.67");
        assertThat(r.getNetUnitPrice()).isNotEqualByComparingTo(r.getRawUnitPrice());
    }

    @Test
    void s29_snapshot_hasAllSpec5Keys() throws Exception {
        Product p = product("1000.00", null);
        CommercialAgreement a = agreement(100);
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.FIXED_PRICE, "800.00", 1));
        a.addRule(rule(RuleScopeType.PRODUCT, p.getId(), PricingRuleType.DISCOUNT_PERCENT, "10", 2));
        agreementRepository.save(a);
        flush();
        JsonNode s = om.readTree(engine.calculate(COMPANY, line("A", p.getId(), "1")).getPricingSnapshot());
        for (String k : List.of("calculated_at", "base_price", "final_price", "raw_unit_price", "currency",
                "exchange_rate", "price_source_type", "agreement_id", "agreement_version",
                "applied_rule_summary", "adjustments")) {
            assertThat(s.has(k)).as("snapshot anahtarı: %s", k).isTrue();
        }
        assertThat(s.get("adjustments")).hasSize(1);
        assertThat(new BigDecimal(s.get("final_price").asText())).isEqualByComparingTo("720.00");
    }

    @Test
    void s30_promotionalFree_zeroPrice_greenBadge() {
        Product p = product("1000.00", null);
        agreementWith(p, PricingRuleType.PROMOTIONAL_FREE, "0", RuleScopeType.PRODUCT, null, 1);
        flush();
        LineResult r = engine.calculate(COMPANY, line("A", p.getId(), "1"));
        assertThat(r.getNetUnitPrice()).isEqualByComparingTo("0");
        assertThat(r.getBadges()).anySatisfy(b -> assertThat(b.getText()).isEqualTo("Bedelsiz"));
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private String stripTs(String json) throws Exception {
        JsonNode n = om.readTree(json);
        ((com.fasterxml.jackson.databind.node.ObjectNode) n).remove("calculated_at");
        return om.writeValueAsString(n);
    }

    private BigDecimal net(Product p, String qty) {
        return engine.calculate(COMPANY, line("A", p.getId(), qty)).getNetUnitPrice();
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private LineInput line(String ref, Long productId, String qty) {
        LineInput l = new LineInput();
        l.setLineRef(ref);
        l.setProductId(productId);
        l.setQuantity(new BigDecimal(qty));
        l.setPriceType("SALES");
        l.setPartyType("CUSTOMER");
        l.setPartyId(PARTY);
        l.setDocumentDate(DATE);
        return l;
    }

    private Product product(String salesPrice, String secondaryMultiplier) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("F8-P-" + (seq++));
        p.setProductName("F8 Product");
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

    private PriceList defaultList() {
        // ux_price_lists_company_type_default: şirket+tip başına tek varsayılan. Paylaşımlı DB'de
        // UI'dan eklenmiş bir varsayılan olabilir; @Transactional testi için geçici düşürülür.
        em.createNativeQuery("UPDATE price_lists SET is_default = false WHERE company_id = :c "
                        + "AND price_type = 'SALES' AND is_default = true")
                .setParameter("c", COMPANY)
                .executeUpdate();
        PriceList pl = new PriceList();
        pl.setCompanyId(COMPANY);
        pl.setCode("F8-PL-" + (seq++));
        pl.setName("F8 Default");
        pl.setPriceType(PriceType.SALES);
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

    private CommercialAgreement agreement(int priority) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(COMPANY);
        a.setAgreementNo("F8-AGR-" + (seq++));
        a.setVersion(1);
        a.setPartyType(AgreementPartyType.CUSTOMER);
        a.setPartyId(PARTY);
        a.setCurrency("TRY");
        a.setPriority(priority);
        a.setStatus(AgreementStatus.ACTIVE);
        a.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        a.setValidTo(LocalDateTime.of(2030, 1, 1, 0, 0));
        return a;
    }

    private void agreementWith(Product p, PricingRuleType type, String value, RuleScopeType scope, Long scopeId, int order) {
        CommercialAgreement a = agreement(100);
        a.addRule(rule(scope, scope == RuleScopeType.PRODUCT ? p.getId() : scopeId, type, value, order));
        agreementRepository.save(a);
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

    private void seedRate(String code, String rate) {
        ExchangeRate r = new ExchangeRate();
        r.setCurrencyCode(code);
        r.setRateDate(DATE);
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
