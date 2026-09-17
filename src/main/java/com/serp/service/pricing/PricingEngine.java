package com.serp.service.pricing;

import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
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
import com.serp.domain.pricing.PricingEnums.ValidationAction;
import com.serp.repository.CategoryRepository;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CommercialAgreementRuleRepository;
import com.serp.repository.PriceListItemRepository;
import com.serp.repository.PriceListRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.SystemParameterService;
import com.serp.service.pricing.PricingResolutionException.Code;
import com.serp.web.dto.pricing.PricingDtos.Adjustment;
import com.serp.web.dto.pricing.PricingDtos.Badge;
import com.serp.web.dto.pricing.PricingDtos.CalculateRequest;
import com.serp.web.dto.pricing.PricingDtos.CalculateResponse;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 - "Pricing & Contract Engine" FAZ 3 (Core Resolver).
 *
 * <p><b>Fiyat hesabının TEK NİHAİ OTORİTESİ</b> (RULE-001). Akış (spec §1/§4):
 * <pre>
 *   Resolution (Scope -> Specificity -> Priority)  ->  AMBIGUOUS_PRICING_RULE hatası
 *   Base Price (FIXED_PRICE kuralı | Fiyat Listesi kademesi | Ürün Kartı)
 *   Discount Chain (sınırsız adım, calculation_order; Birim Dönüşümü uygulanmış)  [RULE-005]
 *   raw_unit_price (yuvarlanmamış) + final_unit_price (parametrik yuvarlama)      [spec §4.3]
 *   Validation Engine (min fiyat / marj -> ALLOWED|WARNING|BLOCKED)               [spec §6]
 *   -> LineResult + pricing snapshot alanları                                    [spec §5]
 * </pre>
 *
 * <p>RULE-003 (Deterministik): aynı input her zaman %100 aynı çıktıyı üretir - tüm aday
 * listeleri stabil sıralanır ({@code priority DESC, id ASC} / {@code calculation_order ASC,
 * id ASC}).
 */
@Service
public class PricingEngine {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(PricingEngine.class);

    private static final int RAW_SCALE = 6;

    private final CommercialAgreementRepository agreementRepository;
    private final CommercialAgreementRuleRepository ruleRepository;
    private final PriceListRepository priceListRepository;
    private final PriceListItemRepository priceListItemRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final UnitConversionService unitConversion;
    private final PricingCurrencyService currencyService;
    private final PricingValidationService validationService;
    private final SystemParameterService systemParameterService;
    private final com.serp.repository.CustomerRepository customerRepository;
    // bkz. PROGRESS madde 158 - Grup Bazlı Anlaşma: doğrudan anlaşma yoksa tedarikçinin grubuna düşülür.
    private final com.serp.repository.SupplierRepository supplierRepository;
    // bkz. PROGRESS madde 143 - Kampanya katmanı, calculateBatch() sonunda additive olarak
    // çağrılır (bkz. CampaignEngine sınıf yorumu - bu sınıfın iç zincirine HİÇ dokunmaz).
    private final CampaignEngine campaignEngine;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper()
            .findAndRegisterModules()
            // bkz. PROGRESS madde 131 (test.md BUG-08) - snapshot JSON'unda BigDecimal düz ondalık.
            .enable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_BIGDECIMAL_AS_PLAIN);

    public PricingEngine(
            CommercialAgreementRepository agreementRepository,
            CommercialAgreementRuleRepository ruleRepository,
            PriceListRepository priceListRepository,
            PriceListItemRepository priceListItemRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            UnitConversionService unitConversion,
            PricingCurrencyService currencyService,
            PricingValidationService validationService,
            SystemParameterService systemParameterService,
            com.serp.repository.CustomerRepository customerRepository,
            com.serp.repository.SupplierRepository supplierRepository,
            CampaignEngine campaignEngine) {
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.campaignEngine = campaignEngine;
        this.agreementRepository = agreementRepository;
        this.ruleRepository = ruleRepository;
        this.priceListRepository = priceListRepository;
        this.priceListItemRepository = priceListItemRepository;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.unitConversion = unitConversion;
        this.currencyService = currencyService;
        this.validationService = validationService;
        this.systemParameterService = systemParameterService;
    }

    @Transactional(readOnly = true)
    public CalculateResponse calculateBatch(Long companyId, CalculateRequest request) {
        // spec §4.2 DOCUMENT_LEVEL kademe: aynı ürünün belgedeki TOPLAM temel-birim miktarı.
        Map<Long, BigDecimal> docBaseQtyByProduct = new java.util.HashMap<>();
        for (LineInput l : request.getLines()) {
            if (l.getProductId() == null || l.getQuantity() == null) {
                continue;
            }
            Product p = productRepository.findById(l.getProductId()).orElse(null);
            if (p == null) {
                continue;
            }
            BigDecimal base = unitConversion.toBaseQuantity(p, l.getQuantity(), l.getUnit());
            docBaseQtyByProduct.merge(l.getProductId(), base, BigDecimal::add);
        }

        CalculateResponse resp = new CalculateResponse();
        for (LineInput line : request.getLines()) {
            resp.getLines().add(calculateLine(companyId, line, docBaseQtyByProduct));
        }
        // bkz. PROGRESS madde 143 - Kampanya (additive katman); yalnızca calculateBatch()'te
        // çağrılır (BASKET/tekil kampanyalar belge bağlamı gerektirir - tekil calculate() bunu
        // desteklemez, DOCUMENT_LEVEL kademe hesabındaki AYNI asimetri).
        campaignEngine.applyCampaigns(companyId, request.getLines(), resp.getLines());
        return resp;
    }

    @Transactional(readOnly = true)
    public LineResult calculate(Long companyId, LineInput line) {
        Map<Long, BigDecimal> single = new java.util.HashMap<>();
        if (line.getProductId() != null && line.getQuantity() != null) {
            Product p = productRepository.findById(line.getProductId()).orElse(null);
            if (p != null) {
                single.put(line.getProductId(), unitConversion.toBaseQuantity(p, line.getQuantity(), line.getUnit()));
            }
        }
        LineResult result = calculateLine(companyId, line, single);
        // bkz. PROGRESS madde 143 - PricingOverrideService.reconcileLine() (belge KAYIT anındaki
        // gerçek fiyat otoritesi) bu TEKİL yolu kullanır - Kampanya'nın yalnızca calculateBatch()'e
        // (önizleme) bağlanması SAVE'de kampanyasız fiyata dönmesine yol açardı. BASKET (sepet
        // eşiği, belge-geneli bağlam gerektirir) bu tekil çağrıda doğal olarak atlanır (bkz.
        // CampaignEngine - DOCUMENT_LEVEL kademe hesabındaki AYNI, bu kod tabanında zaten kabul
        // edilmiş asimetri) - yalnızca FAZ 2 kapsamı (ürün/kategori bazlı) burada da uygulanır.
        // NOT: mutable liste - CampaignEngine hediye ürün kampanyasında (FAZ 4) listeye sentetik
        // satır EKLEYEBİLİR; tekil calculate() yolunda bu ek satırlar yok sayılır (yalnızca
        // result[0] döner), hediye satırları calculateBatch() (önizleme) yolunda oluşur.
        java.util.List<LineResult> single1 = new java.util.ArrayList<>(java.util.List.of(result));
        campaignEngine.applyCampaigns(companyId, new java.util.ArrayList<>(java.util.List.of(line)), single1);
        return result;
    }

    // ─────────────────────────────────────────────────────────────────────────

    private LineResult calculateLine(Long companyId, LineInput in, Map<Long, BigDecimal> docBaseQtyByProduct) {
        LineResult r = new LineResult();
        r.setLineRef(in.getLineRef());
        r.setProductId(in.getProductId());

        Product product = productRepository
                .findById(in.getProductId())
                .filter(p -> companyId.equals(p.getCompanyId()) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .orElseThrow(() -> new IllegalArgumentException("Ürün bulunamadı: id=" + in.getProductId()));

        PriceType priceType = PriceType.valueOf(nz(in.getPriceType(), "SALES").toUpperCase());
        LocalDate docDate = in.getDocumentDate() != null ? in.getDocumentDate() : LocalDate.now();
        BigDecimal qty = nz(in.getQuantity());
        BigDecimal lineBaseQty = unitConversion.toBaseQuantity(product, qty, in.getUnit());
        BigDecimal docBaseQty = docBaseQtyByProduct.getOrDefault(in.getProductId(), lineBaseQty);

        String productCurrency = "TRY";
        String targetCurrency = nz(in.getTargetCurrency(), productCurrency).toUpperCase();

        // ── (A) Manuel override (spec §7) ───────────────────────────────────
        if (in.getManualUnitPrice() != null) {
            BigDecimal net = in.getManualUnitPrice();
            fill(r, net, net, targetCurrency, BigDecimal.ONE, "MANUAL_OVERRIDE", null, null, null, null,
                    "Manuel fiyat girişi", List.of());
            runValidation(companyId, r, product, priceType, net, productCostIn(companyId, product, targetCurrency, docDate));
            r.getBadges().add(new Badge("Manuel Fiyat", "blue",
                    "Kullanıcı elle girdi: " + strip(net) + " " + targetCurrency));
            return finish(r);
        }

        // ── (B) Bedelsiz / FOC (spec §4.4) ─────────────────────────────────
        List<CandidateRule> candidateRules = resolveCandidateRules(companyId, priceType, in.getPartyType(), in.getPartyId(),
                docDate, product, lineBaseQty, docBaseQty);
        boolean promoFree = candidateRules.stream().anyMatch(c -> c.rule.getRuleType() == PricingRuleType.PROMOTIONAL_FREE);
        if (Boolean.TRUE.equals(in.getIsFreeOfCharge()) || promoFree) {
            CandidateRule fr = candidateRules.stream()
                    .filter(c -> c.rule.getRuleType() == PricingRuleType.PROMOTIONAL_FREE)
                    .findFirst().orElse(null);
            fill(r, BigDecimal.ZERO, BigDecimal.ZERO, targetCurrency, BigDecimal.ONE,
                    fr != null ? "COMMERCIAL_AGREEMENT" : "PRODUCT_CARD",
                    fr != null ? fr.agreement.getId() : null, fr != null ? fr.rule.getId() : null,
                    fr != null ? fr.agreement.getId() : null, fr != null ? fr.agreement.getVersion() : null,
                    fr != null ? summary(fr) : "Bedelsiz / Numune kalemi", List.of());
            r.setValidationAction(ValidationAction.ALLOWED.name()); // min fiyat/marj by-pass
            r.getBadges().add(new Badge("Bedelsiz", "green",
                    fr != null ? summary(fr) : "Bu satır bedelsiz (numune/promosyon) olarak işaretlendi"));
            return finish(r);
        }

        // ── (C) Base price: FIXED_PRICE kuralı > Fiyat Listesi > Ürün Kartı ─
        CandidateRule fixedPrice = resolveFixedPrice(candidateRules);
        BigDecimal basePriceBaseUnit;
        String baseCurrency;
        String sourceType;
        Long sourceId;
        Long ruleId;
        Long agreementId;
        Integer agreementVersion;
        String ruleSummary;
        boolean tierGapWarning = false; // bkz. madde 158 F2
        BigDecimal priceListFixedRate = null; // bkz. madde 158 F3 - fiyat listesi sabit kur kilidi
        boolean priceListVatIncluded = false; // bkz. madde 158 F4
        boolean priceListFocItem = false; // bkz. madde 158 F6

        if (fixedPrice != null) {
            baseCurrency = nz(fixedPrice.rule.getCurrency(), nz(fixedPrice.agreement.getCurrency(), targetCurrency)).toUpperCase();
            basePriceBaseUnit = fixedPrice.rule.getValue();
            sourceType = "COMMERCIAL_AGREEMENT";
            sourceId = fixedPrice.agreement.getId();
            ruleId = fixedPrice.rule.getId();
            agreementId = fixedPrice.agreement.getId();
            agreementVersion = fixedPrice.agreement.getVersion();
            ruleSummary = summary(fixedPrice);
            priceListVatIncluded = Boolean.TRUE.equals(fixedPrice.agreement.getVatIncluded());
        } else {
            PriceHit hit = resolvePriceList(companyId, priceType, product, lineBaseQty, docDate,
                    activeAgreements(companyId, priceType, in.getPartyType(), in.getPartyId(), docDate),
                    in.getPartyType(), in.getPartyId());
            if (hit != null) {
                basePriceBaseUnit = unitConversion.normalizeUnitPriceToBase(product, hit.item.getUnitPrice(), hit.item.getUnit());
                baseCurrency = nz(hit.item.getCurrency(), nz(hit.list.getCurrency(), targetCurrency)).toUpperCase();
                sourceType = "PRICE_LIST";
                sourceId = hit.list.getId();
                ruleId = null;
                agreementId = hit.viaAgreementId;
                agreementVersion = null;
                ruleSummary = hit.list.getName() + (hit.item.getMinimumQuantity() != null
                        ? " / kademe: " + strip(hit.item.getMinimumQuantity()) + "+" : "");
                tierGapWarning = hit.tierGap;
                priceListFixedRate = hit.list.getFixedExchangeRate();
                priceListVatIncluded = Boolean.TRUE.equals(hit.list.getVatIncluded());
                priceListFocItem = Boolean.TRUE.equals(hit.item.getIsFoc());
                if (hit.tierGap) {
                    log.warn("Kademe boşluğu: '{}' fiyat listesinde ürün #{} için {} miktarı hiçbir kademe "
                            + "[min,max] aralığına düşmedi; en yakın alt kademe ({}+ birim) fiyatı uygulandı.",
                            hit.list.getName(), product.getId(), strip(lineBaseQty), strip(hit.item.getMinimumQuantity()));
                }
            } else {
                basePriceBaseUnit = priceType == PriceType.SALES ? nz(product.getSalesPrice()) : nz(product.getPurchasePrice());
                baseCurrency = "TRY";
                sourceType = "PRODUCT_CARD";
                sourceId = product.getId();
                ruleId = null;
                agreementId = null;
                agreementVersion = null;
                ruleSummary = "Ürün kartı " + (priceType == PriceType.SALES ? "satış" : "alış") + " fiyatı";
            }
        }

        // ── (C.0) Fiyat listesi FOC kalemi (spec §3 S9, madde 158 F6) - bedelsiz + doğrulama by-pass ──
        if (priceListFocItem) {
            fill(r, BigDecimal.ZERO, BigDecimal.ZERO, targetCurrency, BigDecimal.ONE,
                    "PRICE_LIST", sourceId, null, null, null,
                    ruleSummary + " (bedelsiz / FOC)", List.of());
            r.setValidationAction(ValidationAction.ALLOWED.name());
            r.getBadges().add(new Badge("Bedelsiz", "green",
                    "Fiyat listesinde bedelsiz (FOC) kalem olarak tanımlı - min fiyat/marj doğrulaması atlanır"));
            return finish(r);
        }

        // ── (C.1) KDV Dahil → KDV Hariç normalizasyonu (spec §3 S6, madde 158 F4) ──
        if (priceListVatIncluded) {
            BigDecimal vatRate = priceType == PriceType.SALES
                    ? nz(product.getSalesVatRate()) : nz(product.getPurchaseVatRate());
            if (vatRate.signum() > 0) {
                BigDecimal divisor = BigDecimal.ONE.add(
                        vatRate.divide(new BigDecimal("100"), 10, RoundingMode.HALF_UP));
                basePriceBaseUnit = basePriceBaseUnit.divide(divisor, RAW_SCALE + 2, RoundingMode.HALF_UP);
            }
        }

        BigDecimal exchangeRate;
        BigDecimal basePriceTarget;
        if (priceListFixedRate != null && priceListFixedRate.signum() > 0
                && !baseCurrency.equalsIgnoreCase(targetCurrency)) {
            // bkz. PROGRESS madde 158 F3 (spec §3 S3) - fiyat listesi sabit kur kilidi: liste para
            // birimi → belge para birimi çevrimi günlük TCMB kuru yerine listedeki kilitli kurla.
            exchangeRate = priceListFixedRate;
            basePriceTarget = basePriceBaseUnit.multiply(priceListFixedRate).setScale(RAW_SCALE, RoundingMode.HALF_UP);
        } else {
            exchangeRate = currencyService.rate(companyId, baseCurrency, targetCurrency, docDate);
            basePriceTarget = currencyService.convert(companyId, basePriceBaseUnit, baseCurrency, targetCurrency, docDate)
                    .setScale(RAW_SCALE, RoundingMode.HALF_UP);
        }

        // ── (D) Discount chain (spec §4.3, RULE-005 sınırsız adım) ─────────
        List<Adjustment> adjustments = new ArrayList<>();
        BigDecimal running = basePriceTarget;
        List<CandidateRule> discountRules = candidateRules.stream()
                .filter(c -> c.rule.getRuleType() == PricingRuleType.DISCOUNT_PERCENT
                        || c.rule.getRuleType() == PricingRuleType.DISCOUNT_AMOUNT
                        || c.rule.getRuleType() == PricingRuleType.QUANTITY_TIER)
                .sorted(Comparator
                        .comparingInt((CandidateRule c) -> c.rule.getCalculationOrder())
                        .thenComparing(c -> -c.agreement.getPriority())
                        .thenComparing(c -> c.rule.getId()))
                .toList();

        // bkz. PROGRESS madde 155 FAZ 8 — YÜZDE iskontoları öncelik sırasıyla ayrı alanlara çıkar
        // (belge satırının İSK 1/2/3 % alanları); TUTAR iskontoları birim başına toplanır.
        // İlk uygulanan anlaşma kuralı, taban ürün kartından gelse bile atıf kaynağıdır.
        List<BigDecimal> pctRates = new ArrayList<>();
        BigDecimal amtPerUnitTotal = BigDecimal.ZERO;
        CandidateRule firstDiscountRule = discountRules.isEmpty() ? null : discountRules.get(0);

        int order = 1;
        for (CandidateRule c : discountRules) {
            CommercialAgreementRule rule = c.rule;
            if (rule.getRuleType() == PricingRuleType.DISCOUNT_AMOUNT) {
                BigDecimal amtPerBase = currencyService.convert(companyId,
                        rule.getValue(), nz(rule.getCurrency(), nz(c.agreement.getCurrency(), targetCurrency)).toUpperCase(),
                        targetCurrency, docDate);
                BigDecimal applied = running.min(amtPerBase); // net sıfırın altına düşmez
                running = running.subtract(applied);
                amtPerUnitTotal = amtPerUnitTotal.add(applied);
                adjustments.add(new Adjustment("DISCOUNT_AMOUNT", null, applied.setScale(RAW_SCALE, RoundingMode.HALF_UP), order++));
            } else {
                BigDecimal rate = rule.getValue();
                BigDecimal amount = running.multiply(rate).divide(new BigDecimal("100"), RAW_SCALE, RoundingMode.HALF_UP);
                running = running.subtract(amount);
                pctRates.add(rate);
                adjustments.add(new Adjustment(
                        rule.getRuleType() == PricingRuleType.QUANTITY_TIER ? "QUANTITY_TIER_DISCOUNT" : "AGREEMENT_DISCOUNT",
                        rate, amount, order++));
            }
            if (running.signum() < 0) {
                running = BigDecimal.ZERO;
            }
        }

        BigDecimal rawUnitPrice = running.setScale(RAW_SCALE, RoundingMode.HALF_UP);
        BigDecimal finalUnitPrice = round(companyId, rawUnitPrice);

        fill(r, basePriceTarget.stripTrailingZeros(), rawUnitPrice, targetCurrency, exchangeRate,
                sourceType, sourceId, ruleId, agreementId, agreementVersion, ruleSummary, adjustments);
        r.setNetUnitPrice(finalUnitPrice);

        // ── Split iskonto + atıf düzeltmesi (madde 155 FAZ 8) ──────────────
        if (firstDiscountRule != null && !"COMMERCIAL_AGREEMENT".equals(r.getPriceSourceType())) {
            r.setPriceSourceType("COMMERCIAL_AGREEMENT");
            r.setPriceSourceId(firstDiscountRule.agreement.getId());
            r.setAgreementId(firstDiscountRule.agreement.getId());
            r.setAgreementVersion(firstDiscountRule.agreement.getVersion());
            if (r.getPriceRuleId() == null) {
                r.setPriceRuleId(firstDiscountRule.rule.getId());
            }
        }
        if (!pctRates.isEmpty()) {
            r.setDiscountRate1(pctRates.get(0));
            if (pctRates.size() > 1) {
                r.setDiscountRate2(pctRates.get(1));
            }
            if (pctRates.size() > 2) {
                r.setDiscountRate3(pctRates.get(2));
            }
        }
        if (amtPerUnitTotal.signum() > 0) {
            r.setDiscountAmountPerUnit(amtPerUnitTotal.setScale(RAW_SCALE, RoundingMode.HALF_UP));
        }

        // ── (E) Validation (spec §6) ──────────────────────────────────────
        runValidation(companyId, r, product, priceType, finalUnitPrice, productCostIn(companyId, product, targetCurrency, docDate));

        // ── (F) Rozetler (spec §2) ────────────────────────────────────────
        buildBadges(r, fixedPrice, candidateRules, sourceType, ruleSummary, basePriceTarget, finalUnitPrice, targetCurrency);
        // bkz. UI/UX paketi madde 5/6 Ortak Desen #3 - KDV Rozeti: kullanıcının birim fiyatı KDV'yle
        // karıştırıp yanlış yorumlamasını önlemek için, kaynağın (fiyat listesi/anlaşma) KDV dahil/hariç
        // ayarı satır rozeti olarak yansıtılır. Ürün kartından gelen fiyatlarda bu ayar yok (rozet gösterilmez).
        if ("PRICE_LIST".equals(sourceType) || fixedPrice != null) {
            r.getBadges().add(new Badge(priceListVatIncluded ? "KDV Dahil" : "KDV Hariç", "gray",
                    priceListVatIncluded
                            ? "Kaynak fiyat KDV dahildi; motor bu satır için net (KDV hariç) fiyata çevirdi."
                            : "Kaynak fiyat KDV hariç girildi."));
        }
        if (tierGapWarning) {
            // bkz. madde 158 F2 (spec §3 S1) - kademe boşluğunda alt kademeye düşüldü; kullanıcıya uyarı.
            r.getBadges().add(new Badge("Kademe Boşluğu", "amber",
                    "Girilen miktar tanımlı bir fiyat kademesine düşmedi; en yakın alt kademe fiyatı uygulandı."));
            r.getValidationMessages().add("Kademe boşluğu: en yakın alt kademe fiyatı uygulandı.");
        }
        return finish(r);
    }

    /** spec §5 - LineResult'tan pricing_snapshot JSON'unu üretip yazar. */
    private LineResult finish(LineResult r) {
        try {
            java.util.LinkedHashMap<String, Object> snap = new java.util.LinkedHashMap<>();
            snap.put("calculated_at", java.time.Instant.now().toString());
            snap.put("base_price", r.getBaseUnitPrice());
            snap.put("final_price", r.getNetUnitPrice());
            snap.put("raw_unit_price", r.getRawUnitPrice());
            snap.put("currency", r.getCurrency());
            snap.put("exchange_rate", r.getExchangeRate());
            snap.put("price_source_type", r.getPriceSourceType());
            snap.put("agreement_id", r.getAgreementId());
            snap.put("agreement_version", r.getAgreementVersion());
            snap.put("applied_rule_summary", r.getAppliedRuleSummary());
            snap.put("adjustments", r.getAdjustments());
            r.setPricingSnapshot(objectMapper.writeValueAsString(snap));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            r.setPricingSnapshot(null);
        }
        return r;
    }

    /**
     * bkz. PROGRESS madde 158 F5 (spec §3 S7) - geçerlilik penceresi kontrolü. "Bugün" tarihli
     * belgelerde gerçek zaman-damgalı (an) kıyas ({@code TIMESTAMPTZ} sütunlar, V161); geçmiş/
     * gelecek tarihli belgelerde gün-bazlı (alt-gün hassasiyeti anlamsız).
     */
    private static boolean windowActive(LocalDateTime validFrom, LocalDateTime validTo, LocalDate docDate) {
        if (docDate != null && docDate.isEqual(LocalDate.now())) {
            return PricingValidityWindow.isActiveAtInstant(validFrom, validTo, LocalDateTime.now());
        }
        return PricingValidityWindow.isActiveOn(validFrom, validTo, docDate);
    }

    // ── Resolution ──────────────────────────────────────────────────────────

    private List<CommercialAgreement> activeAgreements(
            Long companyId, PriceType priceType, String partyType, Long partyId, LocalDate docDate) {
        if (partyType == null || partyId == null) {
            return List.of();
        }
        AgreementPartyType pt;
        try {
            pt = AgreementPartyType.valueOf(partyType.toUpperCase());
        } catch (RuntimeException e) {
            return List.of();
        }
        // SALES belgesi -> CUSTOMER sözleşmesi, PURCHASE -> SUPPLIER (tutarlılık kontrolü)
        if ((priceType == PriceType.SALES && pt != AgreementPartyType.CUSTOMER)
                || (priceType == PriceType.PURCHASE && pt != AgreementPartyType.SUPPLIER)) {
            return List.of();
        }

        // 1) Cariye DOĞRUDAN bağlı anlaşma
        List<CommercialAgreement> direct = fetchActiveAgreements(companyId, pt, partyId, docDate);
        if (!direct.isEmpty()) {
            return direct;
        }

        // 2) bkz. PROGRESS madde 158 (Grup Bazlı Anlaşma) - doğrudan anlaşma yoksa carinin bağlı
        // olduğu grubun grup anlaşmasına düşülür (spec §1 STAGE 1 -> grup kademesi).
        AgreementPartyType groupPt = priceType == PriceType.SALES
                ? AgreementPartyType.CUSTOMER_GROUP : AgreementPartyType.SUPPLIER_GROUP;
        Long groupId = priceType == PriceType.SALES
                ? customerRepository.findById(partyId).map(c -> c.getCustomerGroupId()).orElse(null)
                : supplierRepository.findById(partyId).map(s -> s.getSupplierGroupId()).orElse(null);
        if (groupId == null) {
            return List.of();
        }
        return fetchActiveAgreements(companyId, groupPt, groupId, docDate);
    }

    private List<CommercialAgreement> fetchActiveAgreements(
            Long companyId, AgreementPartyType pt, Long partyId, LocalDate docDate) {
        return agreementRepository
                .findByCompanyIdAndPartyTypeAndPartyIdAndStatusAndIsDeletedFalse(companyId, pt, partyId, AgreementStatus.ACTIVE)
                .stream()
                // bkz. test.md CODE-09 - gün-bazlı, her iki uç dahil geçerlilik penceresi (tek kaynak).
                .filter(a -> windowActive(a.getValidFrom(), a.getValidTo(), docDate))
                .sorted(Comparator.comparingInt(CommercialAgreement::getPriority).reversed()
                        .thenComparing(CommercialAgreement::getId))
                .toList();
    }

    private List<CandidateRule> resolveCandidateRules(
            Long companyId, PriceType priceType, String partyType, Long partyId, LocalDate docDate,
            Product product, BigDecimal lineBaseQty, BigDecimal docBaseQty) {
        List<CommercialAgreement> agreements = activeAgreements(companyId, priceType, partyType, partyId, docDate);
        if (agreements.isEmpty()) {
            return List.of();
        }
        List<Long> ids = agreements.stream().map(CommercialAgreement::getId).toList();
        Map<Long, CommercialAgreement> byId = agreements.stream()
                .collect(Collectors.toMap(CommercialAgreement::getId, a -> a));

        List<CandidateRule> out = new ArrayList<>();
        for (CommercialAgreementRule rule : ruleRepository.findByAgreementIdInAndIsActiveTrue(ids)) {
            CommercialAgreement agr = byId.get(rule.getAgreement().getId());
            if (agr == null) {
                continue;
            }
            int spec = scopeMatch(rule, product);
            if (spec < 0) {
                continue;
            }
            BigDecimal effectiveQty = rule.getTierEvaluationScope() == TierEvaluationScope.DOCUMENT_LEVEL
                    ? docBaseQty : lineBaseQty;
            if (!qtyInRange(rule, effectiveQty)) {
                continue;
            }
            out.add(new CandidateRule(agr, rule, spec));
        }
        return out;
    }

    /** @return spesifiklik puanı (PRODUCT=4 .. ALL_PRODUCTS=1) ya da -1 (eşleşmiyor). */
    private int scopeMatch(CommercialAgreementRule rule, Product product) {
        return switch (rule.getScopeType()) {
            case ALL_PRODUCTS -> 1;
            case CATEGORY -> (rule.getScopeId() != null && rule.getScopeId().equals(product.getCategoryId())) ? 2 : -1;
            case PRODUCT_GROUP -> productInCategorySubtree(product, rule.getScopeId()) ? 3 : -1;
            case PRODUCT -> (rule.getScopeId() != null && rule.getScopeId().equals(product.getId())) ? 4 : -1;
        };
    }

    private boolean productInCategorySubtree(Product product, Long groupCategoryId) {
        if (groupCategoryId == null || product.getCategoryId() == null) {
            return false;
        }
        if (groupCategoryId.equals(product.getCategoryId())) {
            return true;
        }
        Category group = categoryRepository.findById(groupCategoryId).orElse(null);
        Category own = categoryRepository.findById(product.getCategoryId()).orElse(null);
        if (group == null || own == null || group.getPath() == null || own.getPath() == null) {
            return false;
        }
        return own.getPath().startsWith(group.getPath());
    }

    private static boolean qtyInRange(CommercialAgreementRule rule, BigDecimal qty) {
        BigDecimal min = rule.getMinimumQuantity() == null ? BigDecimal.ZERO : rule.getMinimumQuantity();
        if (qty.compareTo(min) < 0) {
            return false;
        }
        return rule.getMaximumQuantity() == null || qty.compareTo(rule.getMaximumQuantity()) <= 0;
    }

    /** spec §4.1 - en spesifik FIXED_PRICE; aynı spesifiklik + aynı priority'de >1 ise AMBIGUOUS. */
    private CandidateRule resolveFixedPrice(List<CandidateRule> candidates) {
        // bkz. test.md GAP-05 - QUANTITY_TIER_PRICE (kademeye özgü sabit fiyat) FIXED_PRICE gibi
        // taban fiyatı EZER; miktar aralığı filtresi resolveCandidateRules'ta zaten uygulandığından
        // eşleşen bir kademe-fiyatı varsa düz FIXED_PRICE'a göre ÖNCELİKLİDİR (daha spesifik niyet).
        List<CandidateRule> tierPrice = candidates.stream()
                .filter(c -> c.rule.getRuleType() == PricingRuleType.QUANTITY_TIER_PRICE)
                .toList();
        List<CandidateRule> fixed = tierPrice.isEmpty()
                ? candidates.stream().filter(c -> c.rule.getRuleType() == PricingRuleType.FIXED_PRICE).toList()
                : tierPrice;
        if (fixed.isEmpty()) {
            return null;
        }
        int maxSpec = fixed.stream().mapToInt(c -> c.specificity).max().orElse(-1);
        List<CandidateRule> top = fixed.stream()
                .filter(c -> c.specificity == maxSpec)
                .sorted(Comparator.comparingInt((CandidateRule c) -> -c.agreement.getPriority())
                        .thenComparing(c -> c.rule.getId()))
                .toList();
        if (top.size() > 1 && top.get(0).agreement.getPriority().equals(top.get(1).agreement.getPriority())) {
            throw new PricingResolutionException(Code.AMBIGUOUS_PRICING_RULE, String.format(
                    "Belirsiz fiyat kuralı: aynı spesifiklik (%d) ve aynı öncelik (%d) seviyesinde birden fazla FIXED_PRICE kuralı var (sözleşmeler: %s).",
                    maxSpec, top.get(0).agreement.getPriority(),
                    top.stream().map(c -> c.agreement.getAgreementNo()).distinct().toList()));
        }
        return top.get(0);
    }

    private PriceHit resolvePriceList(
            Long companyId, PriceType priceType, Product product, BigDecimal lineBaseQty, LocalDate docDate,
            List<CommercialAgreement> agreements, String partyType, Long partyId) {
        LocalDateTime now = docDate.atStartOfDay();
        // 1) Sözleşmeye bağlı fiyat listesi (cari-özel) - öncelikli sözleşmeden başla
        for (CommercialAgreement agr : agreements) {
            if (agr.getPriceListId() == null) {
                continue;
            }
            TierMatch tm = matchItem(agr.getPriceListId(), product, lineBaseQty, priceType, now);
            if (tm != null) {
                PriceList pl = priceListRepository.findById(agr.getPriceListId()).orElse(null);
                if (pl != null) {
                    return new PriceHit(pl, tm.item(), agr.getId(), tm.gap());
                }
            }
        }
        // bkz. PROGRESS madde 135 ([TC-FIYAT-003/004]) - 1.5) müşteri kartı varsayılan fiyat listesi +
        // müşteri grubu / bölge / satış kanalı kapsamlı fiyat listeleri (spesifik → geniş).
        if (priceType == PriceType.SALES && "CUSTOMER".equalsIgnoreCase(partyType) && partyId != null) {
            var custOpt = customerRepository.findById(partyId);
            if (custOpt.isPresent()) {
                var cust = custOpt.get();
                if (cust.getDefaultPriceListId() != null) {
                    TierMatch tm = matchItem(cust.getDefaultPriceListId(), product, lineBaseQty, priceType, now);
                    PriceList pl = tm == null ? null : priceListRepository.findById(cust.getDefaultPriceListId()).orElse(null);
                    if (pl != null && windowActive(pl.getValidFrom(), pl.getValidTo(), docDate)) {
                        return new PriceHit(pl, tm.item(), null, tm.gap());
                    }
                }
                String[][] scopes = {
                        {"CUSTOMER_GROUP", cust.getCustomerGroupId() == null ? null : String.valueOf(cust.getCustomerGroupId())},
                        {"REGION", cust.getRegionCode()},
                        {"SALES_CHANNEL", cust.getSalesChannel()},
                };
                for (String[] sc : scopes) {
                    if (sc[1] == null || sc[1].isBlank()) {
                        continue;
                    }
                    for (PriceList pl : priceListRepository.findByCompanyIdAndPriceTypeAndStatusAndScopeTypeAndScopeValueAndIsDeletedFalse(
                            companyId, priceType, PriceListStatus.ACTIVE, sc[0], sc[1])) {
                        if (!windowActive(pl.getValidFrom(), pl.getValidTo(), docDate)) {
                            continue;
                        }
                        TierMatch tm = matchItem(pl.getId(), product, lineBaseQty, priceType, now);
                        if (tm != null) {
                            return new PriceHit(pl, tm.item(), null, tm.gap());
                        }
                    }
                }
            }
        }
        // 2) Varsayılan şirket fiyat listesi
        for (PriceList def : priceListRepository.findByCompanyIdAndPriceTypeAndIsDefaultTrueAndStatusAndIsDeletedFalse(
                companyId, priceType, PriceListStatus.ACTIVE)) {
            // bkz. test.md CODE-09 - sözleşme filtresiyle AYNI gün-bazlı geçerlilik semantiği.
            if (windowActive(def.getValidFrom(), def.getValidTo(), docDate)) {
                TierMatch tm = matchItem(def.getId(), product, lineBaseQty, priceType, now);
                if (tm != null) {
                    return new PriceHit(def, tm.item(), null, tm.gap());
                }
            }
        }
        return null;
    }

    /**
     * Fiyat listesindeki bu ürünün, temel-birim miktarına uyan kademe satırı (en dar kademe kazanır).
     *
     * <p>bkz. PROGRESS madde 158 F2 (spec §3 S1 - "Tier Gap"): {@code lineBaseQty} hiçbir kademenin
     * [min, max] aralığına düşmüyorsa (kademe boşluğu ya da tüm kademelerin üstünde) fiyat listesi
     * ATLANMAZ - {@code min <= qty} olan en yüksek min'li kademeye düşülür ve {@code TierMatch.gap()}
     * {@code true} işaretlenir (çağıran {@code log.warn} + uyarı rozeti üretir). Ürünün bu listede
     * hiç kademesi yoksa {@code null} döner (cascade bir sonraki kaynağa geçer).
     */
    private TierMatch matchItem(Long priceListId, Product product, BigDecimal lineBaseQty, PriceType priceType, LocalDateTime now) {
        List<PriceListItem> all = priceListItemRepository
                .findByPriceListIdInAndProductId(List.of(priceListId), product.getId());
        if (all.isEmpty()) {
            return null;
        }
        Comparator<PriceListItem> byMinBase = Comparator
                .comparing(it -> unitConversion.toBaseQuantity(product, nz(it.getMinimumQuantity()), it.getUnit()));

        PriceListItem exact = all.stream()
                .filter(it -> {
                    BigDecimal minBase = unitConversion.toBaseQuantity(product, nz(it.getMinimumQuantity()), it.getUnit());
                    BigDecimal maxBase = it.getMaximumQuantity() == null ? null
                            : unitConversion.toBaseQuantity(product, it.getMaximumQuantity(), it.getUnit());
                    return lineBaseQty.compareTo(minBase) >= 0 && (maxBase == null || lineBaseQty.compareTo(maxBase) <= 0);
                })
                .max(byMinBase)
                .orElse(null);
        if (exact != null) {
            return new TierMatch(exact, false);
        }
        // Kademe boşluğu / üst taşma: qty'den KÜÇÜK ya da eşit min'e sahip en yüksek min'li kademeye düş.
        PriceListItem lower = all.stream()
                .filter(it -> lineBaseQty.compareTo(
                        unitConversion.toBaseQuantity(product, nz(it.getMinimumQuantity()), it.getUnit())) >= 0)
                .max(byMinBase)
                .orElse(null);
        return lower == null ? null : new TierMatch(lower, true);
    }

    // ── Validation / rounding / badges ──────────────────────────────────────

    private void runValidation(Long companyId, LineResult r, Product product, PriceType priceType,
            BigDecimal netUnitPrice, BigDecimal unitCost) {
        PricingValidationService.Result v = validationService.validate(companyId, product, priceType, netUnitPrice, unitCost);
        r.setValidationAction(v.action().name());
        r.setValidationMessages(new ArrayList<>(v.messages()));
        if (v.action() == ValidationAction.WARNING) {
            r.getBadges().add(new Badge("Uyarı", "amber", String.join(" ", v.messages())));
        } else if (v.action() == ValidationAction.BLOCKED) {
            r.getBadges().add(new Badge("Engellendi", "red", String.join(" ", v.messages())));
        }
    }

    private BigDecimal productCostIn(Long companyId, Product product, String targetCurrency, LocalDate docDate) {
        BigDecimal cost = nz(product.getPurchasePrice());
        return currencyService.convert(companyId, cost, "TRY", targetCurrency, docDate);
    }

    private BigDecimal round(Long companyId, BigDecimal raw) {
        int scale = systemParameterService.getInteger(companyId, "PRICING_PRICE_SCALE", 2);
        RoundingMode mode;
        try {
            mode = RoundingMode.valueOf(systemParameterService.getString(companyId, "PRICING_ROUND_MODE", "HALF_UP").trim().toUpperCase());
        } catch (RuntimeException e) {
            mode = RoundingMode.HALF_UP;
        }
        return raw.setScale(scale, mode);
    }

    private void buildBadges(LineResult r, CandidateRule fixedPrice, List<CandidateRule> candidateRules,
            String sourceType, String ruleSummary, BigDecimal basePrice, BigDecimal finalPrice, String currency) {
        boolean hasTier = candidateRules.stream().anyMatch(c -> c.rule.getRuleType() == PricingRuleType.QUANTITY_TIER);
        boolean hasAgreementDiscount = candidateRules.stream().anyMatch(c ->
                c.rule.getRuleType() == PricingRuleType.DISCOUNT_PERCENT || c.rule.getRuleType() == PricingRuleType.DISCOUNT_AMOUNT);
        String tip = String.format("%s uygulandı. Liste: %s, Net: %s %s.",
                ruleSummary, strip(basePrice), strip(finalPrice), currency);

        if (fixedPrice != null || hasAgreementDiscount) {
            BigDecimal totalPct = basePrice.signum() == 0 ? BigDecimal.ZERO
                    : basePrice.subtract(finalPrice).multiply(new BigDecimal("100"))
                    .divide(basePrice, 0, RoundingMode.HALF_UP);
            r.getBadges().add(0, new Badge(
                    fixedPrice != null ? "Sözleşme Fiyatı" : "Sözleşme: %" + totalPct.toPlainString(), "green", tip));
        } else if ("PRICE_LIST".equals(sourceType)) {
            r.getBadges().add(0, new Badge("Liste Fiyatı", "purple", tip));
        }
        if (hasTier) {
            r.getBadges().add(new Badge("Kademeli İskonto", "blue", tip));
        }
    }

    private static void fill(LineResult r, BigDecimal base, BigDecimal raw, String currency, BigDecimal xrate,
            String sourceType, Long sourceId, Long ruleId, Long agreementId, Integer agreementVersion,
            String summary, List<Adjustment> adjustments) {
        r.setBaseUnitPrice(base);
        r.setRawUnitPrice(raw);
        r.setNetUnitPrice(raw);
        r.setCurrency(currency);
        r.setExchangeRate(xrate);
        r.setPriceSourceType(sourceType);
        r.setPriceSourceId(sourceId);
        r.setPriceRuleId(ruleId);
        r.setAgreementId(agreementId);
        r.setAgreementVersion(agreementVersion);
        r.setAppliedRuleSummary(summary);
        r.setAdjustments(new ArrayList<>(adjustments));
    }

    private String summary(CandidateRule c) {
        return String.format("%s / %s%s", c.agreement.getAgreementNo(), c.rule.getScopeType(),
                c.rule.getScopeId() != null ? " #" + c.rule.getScopeId() : "");
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String nz(String v, String d) {
        return (v == null || v.isBlank()) ? d : v;
    }

    private static String strip(BigDecimal v) {
        return v == null ? "-" : v.stripTrailingZeros().toPlainString();
    }

    /** Plain class (record değil) - alanlara doğrudan erişim, iç kullanım. */
    private static final class CandidateRule {
        final CommercialAgreement agreement;
        final CommercialAgreementRule rule;
        final int specificity;

        CandidateRule(CommercialAgreement agreement, CommercialAgreementRule rule, int specificity) {
            this.agreement = agreement;
            this.rule = rule;
            this.specificity = specificity;
        }
    }

    private static final class PriceHit {
        final PriceList list;
        final PriceListItem item;
        final Long viaAgreementId;
        /** bkz. madde 158 F2 - kademe boşluğu nedeniyle alt kademeye düşüldü. */
        final boolean tierGap;

        PriceHit(PriceList list, PriceListItem item, Long viaAgreementId, boolean tierGap) {
            this.list = list;
            this.item = item;
            this.viaAgreementId = viaAgreementId;
            this.tierGap = tierGap;
        }
    }

    /** bkz. madde 158 F2 - {@link #matchItem} sonucu: bulunan kademe + boşluk (gap) bayrağı. */
    private record TierMatch(PriceListItem item, boolean gap) {}
}
