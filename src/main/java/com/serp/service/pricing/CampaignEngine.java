package com.serp.service.pricing;

import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.Campaign;
import com.serp.domain.pricing.CampaignCondition;
import com.serp.domain.pricing.CampaignReward;
import com.serp.domain.pricing.PricingEnums.CampaignType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CampaignConditionRepository;
import com.serp.repository.CampaignRepository;
import com.serp.repository.CampaignRewardRepository;
import com.serp.repository.CategoryRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.web.dto.pricing.PricingDtos.Adjustment;
import com.serp.web.dto.pricing.PricingDtos.Badge;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 143 FAZ 2 - Kampanya çözümlemesi. {@link PricingEngine#calculateBatch}'in
 * SONUNDA çağrılan, TAMAMEN ADDITIVE bir post-processing adımıdır - {@code PricingEngine}'in
 * {@code calculateLine()}/{@code resolveCandidateRules()} iç zincirine HİÇ dokunmaz (bkz. sınıf
 * yorumundaki mimari karar - {@code CommercialAgreementRule}'a sıkı bağlı candidate-rule
 * mekanizmasına sahte nesnelerle enjeksiyon YAPILMAZ, veri bütünlüğü/audit güvenliği korunur).
 *
 * <p><b>Sıralı bileşik uygulama:</b> Kampanya indirimi, mevcut motorun ürettiği (Cari sözleşme/
 * fiyat listesi zincirinden geçmiş) {@code netUnitPrice}'a SON bir azaltma adımı olarak uygulanır.
 * Çarpmanın değişme özelliği sayesinde bu, kullanıcının istediği "önce Kampanya sonra Cari"
 * formülüyle ({@code Base*(1-K)*(1-C)}) MATEMATİKSEL OLARAK AYNI sonucu verir - iskonto oranları
 * asla toplanmaz (bkz. PROGRESS madde 143 Context).
 *
 * <p>Bu FAZ yalnızca ürün/kategori/müşteri-grubu kapsamlı PERCENTAGE/AMOUNT/TIERED kampanyalarını
 * uygular. BASKET (sepet eşiği) FAZ 3'te, hediye-satır (PROMOTION ödülü) üretimi FAZ 4'tedir.
 */
@Service
public class CampaignEngine {

    private final CampaignRepository campaignRepository;
    private final CampaignConditionRepository conditionRepository;
    private final CampaignRewardRepository rewardRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final CustomerRepository customerRepository;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    public CampaignEngine(
            CampaignRepository campaignRepository,
            CampaignConditionRepository conditionRepository,
            CampaignRewardRepository rewardRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            CustomerRepository customerRepository,
            com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this.campaignRepository = campaignRepository;
        this.conditionRepository = conditionRepository;
        this.rewardRepository = rewardRepository;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.customerRepository = customerRepository;
        this.objectMapper = objectMapper;
    }

    /** bkz. sınıf yorumu - {@code inputs}/{@code results} aynı sırada ve aynı uzunlukta olmalıdır
     * ({@code PricingEngine.calculateBatch}'in ürettiği çift). Sonuçlar YERİNDE (in-place)
     * güncellenir: {@code netUnitPrice} düşürülür, {@code adjustments}/{@code badges} eklenir,
     * {@code pricingSnapshot} yeniden üretilir. */
    @Transactional(readOnly = true)
    public void applyCampaigns(Long companyId, List<LineInput> inputs, List<LineResult> results) {
        LocalDateTime now = LocalDateTime.now();
        List<Campaign> active = campaignRepository
                .findByCompanyIdAndIsActiveTrueAndIsDeletedFalseAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        companyId, now, now);
        // BASKET (FAZ 3) ve hediye-yalnızca (giftProduct dolu, indirim alanı boş) ödüller bu FAZ'da
        // atlanır - yalnızca gerçek indirim (rate/amount) taşıyan ödülleri olan PERCENTAGE/AMOUNT/
        // TIERED/PROMOTION kampanyaları işlenir.
        List<Campaign> candidates = active.stream().filter(c -> c.getCampaignType() != CampaignType.BASKET).toList();
        if (candidates.isEmpty()) {
            return;
        }

        List<Long> campaignIds = candidates.stream().map(Campaign::getId).toList();
        Map<Long, List<CampaignCondition>> conditionsByCampaign = conditionRepository.findByCampaignIdIn(campaignIds)
                .stream().collect(Collectors.groupingBy(c -> c.getCampaign().getId()));
        Map<Long, List<CampaignReward>> rewardsByCampaign = rewardRepository.findByCampaignIdIn(campaignIds)
                .stream().collect(Collectors.groupingBy(r -> r.getCampaign().getId()));

        // bkz. FAZ 4 - hediye ürün ödülü olan kampanyaların ürettiği sentetik bedelsiz satırlar;
        // ana döngü bittikten SONRA results listesine eklenir (parallel inputs/results invaryantı
        // döngü boyunca korunur - calculateBatch bunları yeni kalem satırı olarak döndürür).
        List<LineResult> giftLines = new ArrayList<>();

        for (int i = 0; i < inputs.size(); i++) {
            LineInput in = inputs.get(i);
            LineResult r = results.get(i);
            if (in.getProductId() == null || r.getNetUnitPrice() == null) {
                continue;
            }
            Product product = productRepository.findById(in.getProductId()).orElse(null);
            if (product == null) {
                continue;
            }
            Customer customer = "CUSTOMER".equalsIgnoreCase(in.getPartyType()) && in.getPartyId() != null
                    ? customerRepository.findById(in.getPartyId()).orElse(null) : null;
            BigDecimal qty = in.getQuantity() == null ? BigDecimal.ZERO : in.getQuantity();

            List<Campaign> matching = candidates.stream()
                    .filter(c -> TradeRules.campaignApplies(c.getValidChannels(), c.getCouponCode(), in.getChannel(), in.getCouponCode()))
                    .filter(c -> matches(c, conditionsByCampaign.getOrDefault(c.getId(), List.of()), product, customer, qty))
                    // bkz. test.md CRITICAL-1 - etkin bir ödülü OLMAYAN (negatif/sıfır oran, negatif
                    // tutar, ya da hiç ödülü olmayan - eski bozuk veri) kampanya aday listesinden
                    // ÇIKARILIR; aksi halde non-stackable seçimde "kazanıp" hiçbir indirim üretmez
                    // ve aynı kapsamdaki geçerli kampanyaları gölgeler.
                    .filter(c -> hasEffectiveReward(rewardsByCampaign.getOrDefault(c.getId(), List.of())))
                    .toList();
            if (matching.isEmpty()) {
                continue;
            }

            // bkz. PROGRESS madde 158 F1 (spec §2) - non-stackable (exclusive) varsa YALNIZCA
            // MÜŞTERİYE EN YÜKSEK TOPLAM İNDİRİMİ sağlayan exclusive uygulanır (priority yalnızca
            // eşitlik bozucu: küçük sayı öncelikli); hiç exclusive yoksa TÜM stackable'lar
            // priority sırasıyla (bileşik) uygulanır.
            List<Campaign> nonStackable = matching.stream()
                    .filter(c -> !Boolean.TRUE.equals(c.getIsStackable())).toList();
            List<Campaign> toApply;
            if (!nonStackable.isEmpty()) {
                BigDecimal before = r.getNetUnitPrice();
                Campaign winner = nonStackable.stream()
                        .max(Comparator
                                .comparing((Campaign c) -> campaignLineDiscountValue(
                                        rewardsByCampaign.getOrDefault(c.getId(), List.of()), before, qty))
                                .thenComparing(c -> -c.getPriority())
                                .thenComparing(Campaign::getId))
                        .orElseThrow();
                toApply = List.of(winner);
            } else {
                toApply = matching.stream()
                        .sorted(Comparator.comparingInt(Campaign::getPriority).thenComparing(Campaign::getId)).toList();
            }

            boolean changed = false;
            for (Campaign c : toApply) {
                for (CampaignReward reward : rewardsByCampaign.getOrDefault(c.getId(), List.of())) {
                    BigDecimal before = r.getNetUnitPrice();
                    BigDecimal after = before;
                    BigDecimal appliedAmount;
                    if (reward.getDiscountRate() != null && reward.getDiscountRate().signum() > 0) {
                        appliedAmount = before.multiply(reward.getDiscountRate())
                                .divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
                        after = before.subtract(appliedAmount);
                    } else if (reward.getDiscountAmount() != null && reward.getDiscountAmount().signum() > 0) {
                        appliedAmount = before.min(reward.getDiscountAmount());
                        after = before.subtract(appliedAmount);
                    } else if (reward.getGiftProductId() != null) {
                        // bkz. FAZ 4 - farklı ürün hediye: yeni bir 0 TL sentetik satır üret
                        // (kullanıcı onayı Q3: "farklı ürün + otomatik 0 TL yeni satır").
                        LineResult gift = buildGiftLine(reward, r, c);
                        if (gift != null) {
                            giftLines.add(gift);
                            r.getBadges().add(new Badge("🎁 " + c.getCode(), "green", c.getName() + " (hediye ürün)"));
                            r.setAppliedCampaignId(c.getId());
                        }
                        continue;
                    } else {
                        continue; // boş ödül
                    }
                    if (after.signum() < 0) {
                        after = BigDecimal.ZERO;
                    }
                    r.setNetUnitPrice(after);
                    r.setRawUnitPrice(after);
                    r.getAdjustments().add(new Adjustment("CAMPAIGN_DISCOUNT", reward.getDiscountRate(),
                            before.subtract(after), r.getAdjustments().size() + 1));
                    r.getBadges().add(new Badge("🎁 " + c.getCode(), "purple", c.getName()));
                    changed = true;
                }
                if (changed) {
                    // bkz. sınıf yorumu - satır kayıt anında InvoiceItem.appliedCampaignId'ye
                    // yazılması için ilk uygulanan kampanyayı işaretle (SalesInvoiceController).
                    r.setAppliedCampaignId(c.getId());
                }
            }
            if (changed) {
                resnapshot(r);
            }
        }

        // bkz. FAZ 4 - sentetik hediye satırlarını sonuç listesine ekle (aynı kaynak+ürün için
        // yalnızca bir kez).
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (LineResult gift : giftLines) {
            if (seen.add(gift.getLineRef())) {
                results.add(gift);
            }
        }

        // bkz. UI/UX Yeniden Tasarım Paketi madde 8 - "Sepete Başka Ürün Eklenince Tetiklenen"
        // kampanyaları ADDITIVE ikinci geçiş (yukarıdaki satır-yerel döngüye hiç dokunmaz).
        // sepetteki tüm satırlar aynı kanal/kuponla gelir; tetikleyici geçişi belge geneli olduğundan ilk satırınkini kullanır
        LineInput first = inputs.isEmpty() ? null : inputs.get(0);
        List<Campaign> triggerCandidates = candidates.stream()
                .filter(c -> TradeRules.campaignApplies(c.getValidChannels(), c.getCouponCode(),
                        first == null ? null : first.getChannel(), first == null ? null : first.getCouponCode()))
                .toList();
        applyTriggerCampaigns(triggerCandidates, conditionsByCampaign, rewardsByCampaign, inputs, results);
    }

    /** FAZ 4 - hediye ürün için sentetik bedelsiz {@link LineResult}. Net/ham/liste fiyatı 0;
     * {@code isPromotionalGift=true}. Stok yetersizse {@code giftStockShort=true} (frontend 3
     * seçenekli modalı açar). */
    private LineResult buildGiftLine(CampaignReward reward, LineResult source, Campaign campaign) {
        Product gp = productRepository.findById(reward.getGiftProductId()).orElse(null);
        if (gp == null) {
            return null;
        }
        BigDecimal giftQty = reward.getGiftQuantity() != null && reward.getGiftQuantity().signum() > 0
                ? reward.getGiftQuantity() : BigDecimal.ONE;
        LineResult g = new LineResult();
        g.setLineRef("GIFT-" + (source.getLineRef() == null ? "" : source.getLineRef()) + "-" + gp.getId());
        g.setProductId(gp.getId());
        g.setBaseUnitPrice(BigDecimal.ZERO);
        g.setRawUnitPrice(BigDecimal.ZERO);
        g.setNetUnitPrice(BigDecimal.ZERO);
        g.setCurrency(source.getCurrency());
        g.setExchangeRate(source.getExchangeRate());
        g.setPriceSourceType("CAMPAIGN_GIFT");
        g.setAppliedRuleSummary("Kampanya hediye ürünü: " + campaign.getCode());
        g.setValidationAction("ALLOWED");
        g.setIsPromotionalGift(true);
        g.setGiftSourceLineRef(source.getLineRef());
        g.setAppliedCampaignId(campaign.getId());
        g.getBadges().add(new Badge("🎁 HEDİYE", "green", campaign.getName()));
        BigDecimal stock = gp.getCurrentStock() == null ? BigDecimal.ZERO : gp.getCurrentStock();
        if (stock.compareTo(giftQty) < 0) {
            g.setGiftStockShort(true);
            g.getValidationMessages().add("Hediye ürün stoğu yetersiz (mevcut: " + stock.toPlainString()
                    + ", gereken: " + giftQty.toPlainString() + ").");
        }
        resnapshot(g);
        return g;
    }

    // ─────────────────────────────────────────────────────────────────────────────────────────
    // bkz. PROGRESS madde 143 FAZ 3 - Sepet (BASKET) kampanyası. Satır-bazlı DEĞİL, belge-geneli:
    // {@link com.serp.web.SalesInvoiceController} tüm kalem net matrahlarını KDV oranına göre
    // gruplayıp buraya verir; eşiği geçen aktif BASKET kampanyası çözülür ve indirimi bu KDV
    // gruplarına ORANTILI dağıtılır (ADIM 3.2 - matrah asla yanlış KDV grubundan düşmez).
    // ─────────────────────────────────────────────────────────────────────────────────────────

    /** Sepet kampanyası çözüm sonucu. {@code discountByVatRate} - toplam indirimin her KDV oranı
     * grubuna düşen payı (net ağırlığına göre); çağıran her grubun matrahını VE KDV'sini bu paya
     * göre orantılı azaltır. */
    public record BasketDiscountResult(
            Long campaignId, String code, String name,
            BigDecimal totalDiscount, Map<BigDecimal, BigDecimal> discountByVatRate) {}

    /** @param netByVatRate KDV oranı → o orandaki kalemlerin toplam net matrahı (dip iskonto
     *        SONRASI, ÖTV HARİÇ). Sıralı (LinkedHashMap) verilmelidir - yuvarlama artığı son gruba
     *        yazılır. */
    public Optional<BasketDiscountResult> resolveBasketCampaign(
            Long companyId, Long customerId, Map<BigDecimal, BigDecimal> netByVatRate) {
        return resolveBasketCampaign(companyId, customerId, netByVatRate, null, null);
    }

    /** bkz. Faz S / S1d - kanal ve kupon kodu verilen sepet için (kanal null = ERP satış siparişi). */
    @Transactional(readOnly = true)
    public Optional<BasketDiscountResult> resolveBasketCampaign(
            Long companyId, Long customerId, Map<BigDecimal, BigDecimal> netByVatRate, String channel, String couponCode) {
        BigDecimal docNet = netByVatRate.values().stream()
                .filter(v -> v != null).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (docNet.signum() <= 0) {
            return Optional.empty();
        }
        LocalDateTime now = LocalDateTime.now();
        Customer customer = customerId != null ? customerRepository.findById(customerId).orElse(null) : null;

        List<Campaign> basket = campaignRepository
                .findByCompanyIdAndIsActiveTrueAndIsDeletedFalseAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                        companyId, now, now)
                .stream()
                .filter(c -> c.getCampaignType() == CampaignType.BASKET)
                .filter(c -> TradeRules.campaignApplies(c.getValidChannels(), c.getCouponCode(), channel, couponCode))
                // bkz. ADIM 3.3 - kullanım limiti dolan kampanya SESSİZCE atlanır (hata fırlatmaz).
                .filter(c -> c.getMaxUsageLimit() == null || c.getCurrentUsageCount() == null
                        || c.getCurrentUsageCount() < c.getMaxUsageLimit())
                .toList();
        if (basket.isEmpty()) {
            return Optional.empty();
        }

        List<Long> ids = basket.stream().map(Campaign::getId).toList();
        Map<Long, List<CampaignCondition>> condsByCampaign = conditionRepository.findByCampaignIdIn(ids)
                .stream().collect(Collectors.groupingBy(x -> x.getCampaign().getId()));
        Map<Long, List<CampaignReward>> rewardsByCampaign = rewardRepository.findByCampaignIdIn(ids)
                .stream().collect(Collectors.groupingBy(x -> x.getCampaign().getId()));

        List<Campaign> matching = basket.stream()
                .filter(c -> basketMatches(condsByCampaign.getOrDefault(c.getId(), List.of()), docNet, customer))
                // bkz. test.md CRITICAL-1 - etkin ödülü olmayan sepet kampanyası da gölgeleme yapmasın.
                .filter(c -> hasEffectiveReward(rewardsByCampaign.getOrDefault(c.getId(), List.of())))
                .toList();
        if (matching.isEmpty()) {
            return Optional.empty();
        }

        // bkz. PROGRESS madde 158 F1 (spec §2) - non-stackable sepet kampanyasında da MÜŞTERİYE
        // EN YÜKSEK TOPLAM İNDİRİMİ sağlayan kazanır (priority eşitlik bozucu).
        List<Campaign> nonStackable = matching.stream()
                .filter(c -> !Boolean.TRUE.equals(c.getIsStackable())).toList();
        List<Campaign> toApply;
        if (!nonStackable.isEmpty()) {
            Campaign winner = nonStackable.stream()
                    .max(Comparator
                            .comparing((Campaign c) -> basketCampaignDiscount(
                                    rewardsByCampaign.getOrDefault(c.getId(), List.of()), docNet))
                            .thenComparing(c -> -c.getPriority())
                            .thenComparing(Campaign::getId))
                    .orElseThrow();
            toApply = List.of(winner);
        } else {
            toApply = matching.stream()
                    .sorted(Comparator.comparingInt(Campaign::getPriority).thenComparing(Campaign::getId)).toList();
        }

        BigDecimal totalDiscount = BigDecimal.ZERO;
        BigDecimal remaining = docNet;
        Long winnerId = null;
        String winnerCode = null;
        String winnerName = null;
        for (Campaign c : toApply) {
            BigDecimal cDisc = BigDecimal.ZERO;
            for (CampaignReward rw : rewardsByCampaign.getOrDefault(c.getId(), List.of())) {
                if (rw.getDiscountRate() != null && rw.getDiscountRate().signum() > 0) {
                    cDisc = cDisc.add(remaining.multiply(rw.getDiscountRate())
                            .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
                } else if (rw.getDiscountAmount() != null && rw.getDiscountAmount().signum() > 0) {
                    cDisc = cDisc.add(rw.getDiscountAmount().min(remaining));
                }
            }
            cDisc = cDisc.min(remaining);
            if (cDisc.signum() <= 0) {
                continue;
            }
            totalDiscount = totalDiscount.add(cDisc);
            remaining = remaining.subtract(cDisc);
            if (winnerId == null) {
                winnerId = c.getId();
                winnerCode = c.getCode();
                winnerName = c.getName();
            }
        }
        if (winnerId == null || totalDiscount.signum() <= 0) {
            return Optional.empty();
        }

        // ADIM 3.2 - orantılı KDV dağıtımı: toplam indirimi KDV grupları arasında net ağırlığına
        // göre böl; yuvarlama artığı (kuruş farkı) SON gruba yazılır.
        Map<BigDecimal, BigDecimal> perRate = new LinkedHashMap<>();
        List<Map.Entry<BigDecimal, BigDecimal>> entries = new ArrayList<>(netByVatRate.entrySet());
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < entries.size(); i++) {
            Map.Entry<BigDecimal, BigDecimal> e = entries.get(i);
            BigDecimal share = i == entries.size() - 1
                    ? totalDiscount.subtract(allocated)
                    : totalDiscount.multiply(e.getValue() == null ? BigDecimal.ZERO : e.getValue())
                            .divide(docNet, 2, RoundingMode.HALF_UP);
            allocated = allocated.add(share);
            perRate.put(e.getKey(), share);
        }
        return Optional.of(new BasketDiscountResult(winnerId, winnerCode, winnerName, totalDiscount, perRate));
    }

    /** Sepet eşiği: {@code minAmount}'lu koşulların EN AZ BİRİ karşılanmalı ({@code docNet >=
     * minAmount}); {@code minAmount}'lu koşul yoksa eşik 0 sayılır. Ayrıca bir koşulda
     * {@code targetCustomerGroupId} varsa müşteri o grupta olmalı. */
    private boolean basketMatches(List<CampaignCondition> conditions, BigDecimal docNet, Customer customer) {
        boolean hasThreshold = false;
        boolean thresholdMet = false;
        for (CampaignCondition cond : conditions) {
            if (cond.getTargetCustomerGroupId() != null) {
                if (customer == null || !cond.getTargetCustomerGroupId().equals(customer.getCustomerGroupId())) {
                    return false;
                }
            }
            if (cond.getMinAmount() != null) {
                hasThreshold = true;
                if (docNet.compareTo(cond.getMinAmount()) >= 0) {
                    thresholdMet = true;
                }
            }
        }
        return !hasThreshold || thresholdMet;
    }

    /**
     * bkz. PROGRESS madde 158 F1 (spec §2) - bir kampanyanın bu satırda müşteriye sağlayacağı
     * TAHMİNİ toplam indirim DEĞERİ (para birimi cinsinden): birim başına yüzde/tutar indirimleri
     * sırayla uygulanıp {@code qty} ile çarpılır; hediye ürün ödülü {@code salesPrice × giftQty}
     * olarak eklenir. Yalnızca non-stackable kazananı seçmek için kullanılır (fiyat hesabına
     * girmez - gerçek uygulama ana döngüde yapılır).
     */
    private BigDecimal campaignLineDiscountValue(List<CampaignReward> rewards, BigDecimal beforeUnitPrice, BigDecimal qty) {
        BigDecimal running = beforeUnitPrice == null ? BigDecimal.ZERO : beforeUnitPrice;
        BigDecimal perUnitDiscount = BigDecimal.ZERO;
        BigDecimal giftValue = BigDecimal.ZERO;
        for (CampaignReward rw : rewards) {
            if (rw.getDiscountRate() != null && rw.getDiscountRate().signum() > 0) {
                BigDecimal d = running.multiply(rw.getDiscountRate()).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
                perUnitDiscount = perUnitDiscount.add(d);
                running = running.subtract(d);
            } else if (rw.getDiscountAmount() != null && rw.getDiscountAmount().signum() > 0) {
                BigDecimal d = running.min(rw.getDiscountAmount());
                perUnitDiscount = perUnitDiscount.add(d);
                running = running.subtract(d);
            } else if (rw.getGiftProductId() != null) {
                Product gp = productRepository.findById(rw.getGiftProductId()).orElse(null);
                BigDecimal gq = rw.getGiftQuantity() != null && rw.getGiftQuantity().signum() > 0
                        ? rw.getGiftQuantity() : BigDecimal.ONE;
                if (gp != null && gp.getSalesPrice() != null) {
                    giftValue = giftValue.add(gp.getSalesPrice().multiply(gq));
                }
            }
        }
        BigDecimal q = (qty == null || qty.signum() <= 0) ? BigDecimal.ONE : qty;
        return perUnitDiscount.multiply(q).add(giftValue);
    }

    /** bkz. PROGRESS madde 158 F1 - bir sepet kampanyasının {@code base} matrah üzerinde
     * üreteceği toplam indirim (yüzde + tutar ödülleri toplanır, matrahla sınırlanır). */
    private BigDecimal basketCampaignDiscount(List<CampaignReward> rewards, BigDecimal base) {
        BigDecimal disc = BigDecimal.ZERO;
        for (CampaignReward rw : rewards) {
            if (rw.getDiscountRate() != null && rw.getDiscountRate().signum() > 0) {
                disc = disc.add(base.multiply(rw.getDiscountRate()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP));
            } else if (rw.getDiscountAmount() != null && rw.getDiscountAmount().signum() > 0) {
                disc = disc.add(rw.getDiscountAmount().min(base));
            }
        }
        return disc.min(base);
    }

    /** bkz. test.md CRITICAL-1 - kampanyanın satır fiyatına gerçekten bir etki üreten en az bir
     * ödülü var mı: pozitif (&le;100) indirim oranı, pozitif indirim tutarı veya hediye ürün. */
    private boolean hasEffectiveReward(List<CampaignReward> rewards) {
        BigDecimal hundred = new BigDecimal("100");
        for (CampaignReward r : rewards) {
            if (r.getDiscountRate() != null && r.getDiscountRate().signum() > 0
                    && r.getDiscountRate().compareTo(hundred) <= 0) {
                return true;
            }
            if (r.getDiscountAmount() != null && r.getDiscountAmount().signum() > 0) {
                return true;
            }
            if (r.getGiftProductId() != null) {
                return true;
            }
        }
        return false;
    }

    private boolean matches(Campaign c, List<CampaignCondition> conditions, Product product, Customer customer, BigDecimal qty) {
        // bkz. UI/UX Yeniden Tasarım Paketi madde 8 - "Sepete Başka Ürün Eklenince Tetiklenen"
        // koşulları (triggerByOtherLine=true) BU (line-local) eşleşmede DEĞERLENDİRİLMEZ - onlar
        // yalnızca ayrı, belge-geneli #applyTriggerCampaigns geçişinde işlenir (bkz. sınıf yorumu
        // altındaki not). Bir kampanyanın TÜM koşulları tetikleyiciyse, o kampanya line-local
        // olarak HİÇBİR ZAMAN eşleşmez (yalnızca cross-line geçişte).
        List<CampaignCondition> lineLocal = conditions.stream().filter(cd -> !Boolean.TRUE.equals(cd.getTriggerByOtherLine())).toList();
        if (lineLocal.isEmpty()) {
            return conditions.isEmpty(); // hiç koşul yok -> TÜM ürünlere; yalnızca tetikleyici koşul(lar) var -> hiç eşleşmez
        }
        for (CampaignCondition cond : lineLocal) {
            if (cond.getMinAmount() != null) {
                continue; // sepet koşulu - FAZ 3, satır bazında değerlendirilmez
            }
            boolean scopeOk = (cond.getTargetProductId() == null && cond.getTargetCategoryId() == null
                    && cond.getTargetCustomerGroupId() == null && cond.getTargetCustomerId() == null)
                    || (cond.getTargetProductId() != null && cond.getTargetProductId().equals(product.getId()))
                    || (cond.getTargetCategoryId() != null && productInCategory(product, cond.getTargetCategoryId()))
                    || (cond.getTargetCustomerGroupId() != null && customer != null
                            && cond.getTargetCustomerGroupId().equals(customer.getCustomerGroupId()))
                    || (cond.getTargetCustomerId() != null && customer != null
                            && cond.getTargetCustomerId().equals(customer.getId()));
            if (!scopeOk) {
                continue;
            }
            if (cond.getMinQuantity() != null && qty.compareTo(cond.getMinQuantity()) < 0) {
                continue;
            }
            return true;
        }
        return false;
    }

    /**
     * bkz. UI/UX Yeniden Tasarım Paketi madde 8 - "Sepete Başka Ürün Eklenince Tetiklenen"
     * kampanyaları: {@code applyCampaigns} ana döngüsü SATIR-YEREL'dir (yalnızca o satırın kendi
     * ürün/kategori/müşteri-grubunu kontrol eder), bu yüzden "A alınca B'de indirim" gibi BELGE-
     * GENELİ bir tetikleyici/hedef ayrımını İFADE EDEMEZ. Bu metod TAMAMEN ADDITIVE bir ikinci
     * geçiştir (mevcut satır-yerel mantığa hiç dokunmaz): koşulun {@code targetProductId}'si
     * (tetikleyici ürün) belgede HERHANGİ bir satırda mevcutsa, ödülün {@code giftProductId}'si
     * (BURADA "hangi ürünün satırı indirim alacak" anlamına gelir - normal moddaki "hediye/
     * sentetik satır" anlamından FARKLI, bkz. CampaignReward sınıf yorumu) ile eşleşen TÜM
     * satırlara indirim (oran/tutar) uygulanır. Yeni bir şema/tablo GEREKMEDİ - mevcut
     * targetProductId + giftProductId çifti, {@code triggerByOtherLine} bayrağıyla yeniden
     * yorumlanarak kullanılır. */
    private void applyTriggerCampaigns(List<Campaign> candidates, Map<Long, List<CampaignCondition>> conditionsByCampaign,
            Map<Long, List<CampaignReward>> rewardsByCampaign, List<LineInput> inputs, List<LineResult> results) {
        List<Campaign> triggerCampaigns = candidates.stream()
                .filter(c -> conditionsByCampaign.getOrDefault(c.getId(), List.of()).stream()
                        .anyMatch(cond -> Boolean.TRUE.equals(cond.getTriggerByOtherLine()) && cond.getTargetProductId() != null))
                .filter(c -> hasEffectiveReward(rewardsByCampaign.getOrDefault(c.getId(), List.of())))
                .toList();
        if (triggerCampaigns.isEmpty()) {
            return;
        }
        java.util.Set<Long> productIdsInDoc = new java.util.HashSet<>();
        for (LineInput in : inputs) {
            if (in.getProductId() != null) {
                productIdsInDoc.add(in.getProductId());
            }
        }
        for (Campaign c : triggerCampaigns) {
            boolean triggerPresent = conditionsByCampaign.getOrDefault(c.getId(), List.of()).stream()
                    .filter(cond -> Boolean.TRUE.equals(cond.getTriggerByOtherLine()) && cond.getTargetProductId() != null)
                    .anyMatch(cond -> productIdsInDoc.contains(cond.getTargetProductId()));
            if (!triggerPresent) {
                continue;
            }
            for (int i = 0; i < inputs.size(); i++) {
                LineInput in = inputs.get(i);
                LineResult r = results.get(i);
                if (in.getProductId() == null || r.getNetUnitPrice() == null) {
                    continue;
                }
                boolean changed = false;
                for (CampaignReward reward : rewardsByCampaign.getOrDefault(c.getId(), List.of())) {
                    if (reward.getGiftProductId() == null || !reward.getGiftProductId().equals(in.getProductId())) {
                        continue;
                    }
                    BigDecimal before = r.getNetUnitPrice();
                    BigDecimal after;
                    if (reward.getDiscountRate() != null && reward.getDiscountRate().signum() > 0) {
                        BigDecimal applied = before.multiply(reward.getDiscountRate())
                                .divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
                        after = before.subtract(applied);
                    } else if (reward.getDiscountAmount() != null && reward.getDiscountAmount().signum() > 0) {
                        BigDecimal applied = before.min(reward.getDiscountAmount());
                        after = before.subtract(applied);
                    } else {
                        continue; // trigger modunda giftProductId yalnızca "hedef satır" anlamına gelir - indirim alanı yoksa no-op.
                    }
                    if (after.signum() < 0) {
                        after = BigDecimal.ZERO;
                    }
                    r.setNetUnitPrice(after);
                    r.setRawUnitPrice(after);
                    r.getAdjustments().add(new Adjustment("CAMPAIGN_TRIGGER_DISCOUNT", reward.getDiscountRate(),
                            before.subtract(after), r.getAdjustments().size() + 1));
                    r.getBadges().add(new Badge("🎁 " + c.getCode(), "purple", c.getName() + " (tetiklemeli kampanya)"));
                    changed = true;
                }
                if (changed) {
                    r.setAppliedCampaignId(c.getId());
                    resnapshot(r);
                }
            }
        }
    }

    /** Ürünün kategorisi hedef kategoriyle TAM eşleşir ya da onun ALT AĞACINDADIR (bkz.
     * {@code PricingEngine.productInCategorySubtree} - AYNI, kasıtlı olarak küçük bir kopyası -
     * bkz. sınıf yorumu, PricingEngine'in iç metodlarına bağımlılık İSTENMİYOR). */
    private boolean productInCategory(Product product, Long targetCategoryId) {
        if (product.getCategoryId() == null) {
            return false;
        }
        if (targetCategoryId.equals(product.getCategoryId())) {
            return true;
        }
        Category target = categoryRepository.findById(targetCategoryId).orElse(null);
        Category own = categoryRepository.findById(product.getCategoryId()).orElse(null);
        if (target == null || own == null || target.getPath() == null || own.getPath() == null) {
            return false;
        }
        return own.getPath().startsWith(target.getPath());
    }

    private void resnapshot(LineResult r) {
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
            snap.put("applied_campaign_id", r.getAppliedCampaignId());
            r.setPricingSnapshot(objectMapper.writeValueAsString(snap));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // mevcut snapshot korunur - kampanya adjustment'ı adjustments listesine zaten eklendi.
        }
    }
}
