package com.serp.service.pricing;

import com.serp.domain.common.PartyGroup;
import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.Campaign;
import com.serp.domain.pricing.CampaignCondition;
import com.serp.domain.pricing.CampaignReward;
import com.serp.domain.pricing.PricingEnums.CampaignType;
import com.serp.repository.CampaignRepository;
import com.serp.repository.CategoryRepository;
import com.serp.repository.PartyGroupRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignConditionDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignDto;
import com.serp.web.dto.pricing.PricingAdminDtos.CampaignRewardDto;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 143 - Kampanya CRUD. Mevcut {@code CommercialAgreementService}'in (madde
 * 126 FAZ 4) aksine sözleşme değil - kod-tabanlı, cari-özel OLMAYAN, kullanım limitli bir
 * promosyon kavramı olduğundan versiyonlama/durum-makinesi/çakışma-denetimi YOKTUR (birden fazla
 * kampanyanın aynı ürün/kategoriye eşzamanlı uygulanması {@code priority}/{@code isStackable} ile
 * {@code CampaignEngine}'de - bkz. FAZ 2 - çözülür, burada REDDEDİLMEZ - bu KASITLIDIR).
 */
@Service
public class CampaignService {

    private final CampaignRepository campaignRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final PartyGroupRepository partyGroupRepository;
    private final com.serp.repository.CustomerRepository customerRepository;

    public CampaignService(
            CampaignRepository campaignRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            PartyGroupRepository partyGroupRepository,
            com.serp.repository.CustomerRepository customerRepository) {
        this.campaignRepository = campaignRepository;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.partyGroupRepository = partyGroupRepository;
        this.customerRepository = customerRepository;
    }

    @Transactional(readOnly = true)
    public List<CampaignDto> list(Long companyId) {
        return campaignRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(companyId).stream()
                .map(c -> toDto(c, false))
                .toList();
    }

    @Transactional(readOnly = true)
    public CampaignDto get(Long companyId, Long id) {
        return toDto(load(companyId, id), true);
    }

    @Transactional
    public CampaignDto create(Long companyId, CampaignDto dto) {
        Campaign c = new Campaign();
        c.setCompanyId(companyId);
        applyHeader(c, dto, companyId);
        if (campaignRepository.existsByCompanyIdAndCodeAndIsDeletedFalse(companyId, c.getCode())) {
            throw new BusinessRuleViolationException("Bu kampanya kodu zaten mevcut: " + c.getCode());
        }
        replaceConditions(c, dto.getConditions());
        replaceRewards(c, dto.getRewards());
        c.setCreatedAt(LocalDateTime.now());
        c.setUpdatedAt(LocalDateTime.now());
        return toDto(campaignRepository.save(c), true);
    }

    @Transactional
    public CampaignDto update(Long companyId, Long id, CampaignDto dto) {
        Campaign c = load(companyId, id);
        String newCode = resolveCode(companyId, dto, c.getCode());
        if (!newCode.equals(c.getCode())
                && campaignRepository.existsByCompanyIdAndCodeAndIsDeletedFalse(companyId, newCode)) {
            throw new BusinessRuleViolationException("Bu kampanya kodu zaten mevcut: " + newCode);
        }
        applyHeader(c, dto, companyId);
        if (dto.getConditions() != null) {
            replaceConditions(c, dto.getConditions());
        }
        if (dto.getRewards() != null) {
            replaceRewards(c, dto.getRewards());
        }
        c.setUpdatedAt(LocalDateTime.now());
        return toDto(campaignRepository.save(c), true);
    }

    /** Aktif/Pasif geçişi - kampanya kod-tabanlı basit bir açık/kapalı anahtarı, agreement'taki
     * gibi bir onay/durum makinesi yok (bkz. sınıf yorumu). */
    @Transactional
    public CampaignDto setActive(Long companyId, Long id, boolean active) {
        Campaign c = load(companyId, id);
        c.setIsActive(active);
        c.setUpdatedAt(LocalDateTime.now());
        return toDto(campaignRepository.save(c), true);
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        Campaign c = load(companyId, id);
        if (c.getCurrentUsageCount() != null && c.getCurrentUsageCount() > 0) {
            throw new BusinessRuleViolationException(
                    "Kullanılmış (currentUsageCount>0) kampanya silinemez - bunun yerine Pasif yapın.");
        }
        c.setIsDeleted(true);
        c.setUpdatedAt(LocalDateTime.now());
        campaignRepository.save(c);
    }

    /** bkz. PROGRESS madde 143 FAZ 3 + UI/UX Yeniden Tasarım Paketi madde 8 - "Canlı Simülatör":
     * bir kampanya TASLAĞINI (kaydedilmemiş) gerçekçi bir "sepet" (çoklu ürün satırı) üzerinde
     * test eder - böylece "Sepete Başka Ürün Eklenince Tetiklenen" kampanyalar da (tetikleyici
     * ürün + rewardın hedeflediği FARKLI ürün AYNI sepette) test edilebilir. Hiçbir şey KALICI
     * DEĞİL. Eski tekil-ürün alanları (productId/quantity/unitPrice) geriye dönük uyumluluk için
     * hâlâ desteklenir (tek satırlık bir sepete dönüştürülür). */
    @Transactional(readOnly = true)
    public com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationResult simulate(
            Long companyId, com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationRequest req) {
        var result = new com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationResult();
        CampaignDto dto = req.getCampaign();
        if (dto == null || dto.getCampaignType() == null) {
            throw new BusinessRuleViolationException("Simülasyon için kampanya taslağı zorunludur.");
        }
        CampaignType type = CampaignType.valueOf(dto.getCampaignType().toUpperCase());

        List<com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationLineDto> lines =
                req.getLines() != null && !req.getLines().isEmpty()
                        ? req.getLines()
                        : (req.getProductId() != null
                                ? List.of(lineDto(req.getProductId(), req.getQuantity(), req.getUnitPrice()))
                                : List.of());
        if (lines.isEmpty()) {
            result.getMessages().add("Simülasyon için en az bir ürün satırı gereklidir.");
            return result;
        }

        Long customerGroupId = req.getCustomerId() == null ? null
                : customerRepository.findById(req.getCustomerId())
                        .filter(cu -> companyId.equals(cu.getCompanyId()))
                        .map(com.serp.domain.sales.Customer::getCustomerGroupId)
                        .orElse(null);
        Long customerId = req.getCustomerId();

        record ResolvedLine(Long productId, Product product, java.math.BigDecimal base, java.math.BigDecimal qty) {}
        List<ResolvedLine> resolved = lines.stream().map(l -> {
            Product p = l.getProductId() == null ? null
                    : productRepository.findById(l.getProductId()).filter(x -> companyId.equals(x.getCompanyId())).orElse(null);
            java.math.BigDecimal base = l.getUnitPrice() != null ? l.getUnitPrice()
                    : (p != null && p.getSalesPrice() != null ? p.getSalesPrice() : java.math.BigDecimal.ZERO);
            java.math.BigDecimal qty = l.getQuantity() != null && l.getQuantity().signum() > 0
                    ? l.getQuantity() : java.math.BigDecimal.ONE;
            return new ResolvedLine(l.getProductId(), p, base, qty);
        }).toList();

        java.util.Set<Long> productIdsInCart = resolved.stream().map(ResolvedLine::productId)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());

        List<CampaignConditionDto> allConds = dto.getConditions() == null ? List.of() : dto.getConditions();
        List<CampaignConditionDto> lineLocalConds = allConds.stream()
                .filter(c -> !Boolean.TRUE.equals(c.getTriggerByOtherLine())).toList();
        List<CampaignConditionDto> triggerConds = allConds.stream()
                .filter(c -> Boolean.TRUE.equals(c.getTriggerByOtherLine()) && c.getTargetProductId() != null).toList();
        boolean triggerActive = triggerConds.stream().anyMatch(c -> productIdsInCart.contains(c.getTargetProductId()));

        List<CampaignRewardDto> rewards = dto.getRewards() == null ? List.of() : dto.getRewards();
        java.math.BigDecimal cartNet = resolved.stream()
                .map(rl -> rl.base().multiply(rl.qty())).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);

        for (ResolvedLine rl : resolved) {
            var lr = new com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationLineResult();
            lr.setProductId(rl.productId());
            lr.setProductName(rl.product() != null ? rl.product().getProductName() : null);
            lr.setQuantity(rl.qty());
            lr.setBasePrice(rl.base());
            lr.setFinalPrice(rl.base());
            lr.setUnitDiscount(java.math.BigDecimal.ZERO);
            lr.setLineDiscount(java.math.BigDecimal.ZERO);

            boolean lineLocalMatch;
            if (allConds.isEmpty()) {
                lineLocalMatch = true; // koşulsuz -> tüm ürünlere uygulanır
            } else if (lineLocalConds.isEmpty()) {
                lineLocalMatch = false; // yalnızca tetikleyici koşul(lar) var -> line-local hiç eşleşmez
            } else {
                lineLocalMatch = simulateScopeMatch(lineLocalConds, type, rl.product(), customerGroupId, customerId,
                        rl.qty(), cartNet, lr);
            }

            boolean triggerMatchForThisLine = triggerActive && rl.productId() != null
                    && rewards.stream().anyMatch(rw -> rl.productId().equals(rw.getGiftProductId())
                            && ((rw.getDiscountRate() != null && rw.getDiscountRate().signum() > 0)
                                    || (rw.getDiscountAmount() != null && rw.getDiscountAmount().signum() > 0)));

            if (rl.base().signum() <= 0) {
                lr.getMessages().add("Birim fiyat 0 - indirim hesaplanamadı.");
                result.getLines().add(lr);
                continue;
            }

            java.math.BigDecimal unitPrice = rl.base();
            if (lineLocalMatch) {
                for (CampaignRewardDto rw : rewards) {
                    if (rw.getDiscountRate() != null && rw.getDiscountRate().signum() > 0) {
                        java.math.BigDecimal d = unitPrice.multiply(rw.getDiscountRate())
                                .divide(new java.math.BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
                        unitPrice = unitPrice.subtract(d);
                        lr.getMessages().add("%" + rw.getDiscountRate().stripTrailingZeros().toPlainString() + " indirim uygulandı.");
                    } else if (rw.getDiscountAmount() != null && rw.getDiscountAmount().signum() > 0) {
                        java.math.BigDecimal d = unitPrice.min(rw.getDiscountAmount());
                        unitPrice = unitPrice.subtract(d);
                        lr.getMessages().add(rw.getDiscountAmount().stripTrailingZeros().toPlainString() + " TL indirim uygulandı.");
                    }
                    if (rw.getGiftProductId() != null) {
                        productRepository.findById(rw.getGiftProductId()).ifPresent(gp -> lr.setGiftProductName(gp.getProductName()));
                        lr.setGiftQuantity(rw.getGiftQuantity());
                        lr.getMessages().add("Hediye ürün: " + lr.getGiftProductName()
                                + (rw.getGiftQuantity() != null ? " x " + rw.getGiftQuantity().stripTrailingZeros().toPlainString() : ""));
                    }
                }
            } else if (triggerMatchForThisLine) {
                for (CampaignRewardDto rw : rewards) {
                    if (rw.getGiftProductId() == null || !rw.getGiftProductId().equals(rl.productId())) {
                        continue;
                    }
                    if (rw.getDiscountRate() != null && rw.getDiscountRate().signum() > 0) {
                        java.math.BigDecimal d = unitPrice.multiply(rw.getDiscountRate())
                                .divide(new java.math.BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
                        unitPrice = unitPrice.subtract(d);
                        lr.getMessages().add("Tetiklendi: %" + rw.getDiscountRate().stripTrailingZeros().toPlainString() + " indirim uygulandı.");
                    } else if (rw.getDiscountAmount() != null && rw.getDiscountAmount().signum() > 0) {
                        java.math.BigDecimal d = unitPrice.min(rw.getDiscountAmount());
                        unitPrice = unitPrice.subtract(d);
                        lr.getMessages().add("Tetiklendi: " + rw.getDiscountAmount().stripTrailingZeros().toPlainString() + " TL indirim uygulandı.");
                    }
                }
            }

            boolean thisMatched = lineLocalMatch || triggerMatchForThisLine;
            lr.setMatched(thisMatched);
            if (!thisMatched) {
                if (lr.getMessages().isEmpty()) {
                    lr.getMessages().add("Kampanya koşulları bu satır için sağlanmıyor.");
                }
                result.getLines().add(lr);
                continue;
            }
            if (unitPrice.signum() < 0) {
                unitPrice = java.math.BigDecimal.ZERO;
            }
            lr.setFinalPrice(unitPrice.setScale(2, java.math.RoundingMode.HALF_UP));
            lr.setUnitDiscount(rl.base().subtract(unitPrice).setScale(2, java.math.RoundingMode.HALF_UP));
            lr.setLineDiscount(rl.base().subtract(unitPrice).multiply(rl.qty()).setScale(2, java.math.RoundingMode.HALF_UP));
            result.getLines().add(lr);
        }

        boolean anyMatched = result.getLines().stream().anyMatch(com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationLineResult::isMatched);
        result.setMatched(anyMatched);
        if (!result.getLines().isEmpty()) {
            var first = result.getLines().get(0);
            result.setBasePrice(first.getBasePrice());
            result.setFinalPrice(first.getFinalPrice());
            result.setUnitDiscount(first.getUnitDiscount());
            result.setLineDiscount(first.getLineDiscount());
            result.setGiftProductName(first.getGiftProductName());
            result.setGiftQuantity(first.getGiftQuantity());
            result.getMessages().addAll(first.getMessages());
        }
        return result;
    }

    private static com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationLineDto lineDto(
            Long productId, java.math.BigDecimal quantity, java.math.BigDecimal unitPrice) {
        var l = new com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationLineDto();
        l.setProductId(productId);
        l.setQuantity(quantity);
        l.setUnitPrice(unitPrice);
        return l;
    }

    private boolean simulateScopeMatch(List<CampaignConditionDto> conditions, CampaignType type,
            Product product, Long customerGroupId, Long customerId, java.math.BigDecimal qty, java.math.BigDecimal lineTotal,
            com.serp.web.dto.pricing.PricingAdminDtos.CampaignSimulationLineResult result) {
        if (conditions == null || conditions.isEmpty()) {
            return true;
        }
        for (CampaignConditionDto cond : conditions) {
            if (cond.getMinAmount() != null) {
                if (lineTotal.compareTo(cond.getMinAmount()) < 0) {
                    result.getMessages().add("Sepet tutarı (" + lineTotal.toPlainString()
                            + ") eşiğin (" + cond.getMinAmount().toPlainString() + ") altında.");
                    return false;
                }
                return true; // eşik sağlandı
            }
            boolean scopeOk = (cond.getTargetProductId() == null && cond.getTargetCategoryId() == null
                    && cond.getTargetCustomerGroupId() == null && cond.getTargetCustomerId() == null)
                    || (product != null && cond.getTargetProductId() != null && cond.getTargetProductId().equals(product.getId()))
                    || (product != null && cond.getTargetCategoryId() != null
                            && simulateProductInCategory(product, cond.getTargetCategoryId()))
                    || (cond.getTargetCustomerGroupId() != null && cond.getTargetCustomerGroupId().equals(customerGroupId))
                    || (cond.getTargetCustomerId() != null && cond.getTargetCustomerId().equals(customerId));
            if (!scopeOk) {
                continue;
            }
            if (cond.getMinQuantity() != null && qty.compareTo(cond.getMinQuantity()) < 0) {
                result.getMessages().add("Miktar (" + qty.toPlainString() + ") kademe eşiğinin ("
                        + cond.getMinQuantity().toPlainString() + ") altında.");
                continue;
            }
            return true;
        }
        return false;
    }

    private boolean simulateProductInCategory(Product product, Long targetCategoryId) {
        if (product.getCategoryId() == null) {
            return false;
        }
        if (targetCategoryId.equals(product.getCategoryId())) {
            return true;
        }
        Category target = categoryRepository.findById(targetCategoryId).orElse(null);
        Category own = categoryRepository.findById(product.getCategoryId()).orElse(null);
        return target != null && own != null && target.getPath() != null && own.getPath() != null
                && own.getPath().startsWith(target.getPath());
    }

    // ── internal ────────────────────────────────────────────────────────────

    private Campaign load(Long companyId, Long id) {
        return campaignRepository.findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Kampanya bulunamadı: id=" + id));
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.SystemParameterService systemParameterService;

    /** bkz. Faz S / S1d - kupon kodu: 3-40 karakter A-Z 0-9 _ -, büyük harfe çevrilir, şirket içinde tekil; boş = kuponsuz. */
    private String normalizeCoupon(Long companyId, Long campaignId, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String code = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (!code.matches("[A-Z0-9_-]{3,40}")) {
            throw new BusinessRuleViolationException("Kupon kodu 3-40 karakter olmalı; yalnız harf, rakam, - ve _ kullanılabilir.");
        }
        if (campaignRepository.existsByCompanyIdAndCouponCodeIgnoreCaseAndIsDeletedFalseAndIdNot(companyId, code, campaignId == null ? -1L : campaignId)) {
            throw new BusinessRuleViolationException("Bu kupon kodu başka bir kampanyada kullanılıyor: " + code);
        }
        return code;
    }

    private void applyHeader(Campaign c, CampaignDto dto, Long companyId) {
        c.setCode(resolveCode(companyId, dto, c.getCode()));
        c.setName(req(dto.getName(), "name"));
        c.setCampaignType(CampaignType.valueOf(req(dto.getCampaignType(), "campaignType").toUpperCase()));
        c.setStartDate(dto.getStartDate() != null ? dto.getStartDate() : LocalDateTime.now());
        c.setEndDate(dto.getEndDate() != null ? dto.getEndDate() : LocalDateTime.now().plusMonths(
                systemParameterService.getInteger(companyId, "PRICING_CAMPAIGN_DEFAULT_MONTHS", 1)));
        if (c.getEndDate().isBefore(c.getStartDate())) {
            throw new BusinessRuleViolationException("Bitiş tarihi başlangıçtan önce olamaz.");
        }
        if (dto.getPriority() != null) {
            c.setPriority(dto.getPriority());
        }
        c.setIsStackable(dto.getIsStackable() != null && dto.getIsStackable());
        if (dto.getIsActive() != null) {
            c.setIsActive(dto.getIsActive());
        }
        c.setMaxUsageLimit(dto.getMaxUsageLimit());
        c.setValidChannels(TradeRules.normalizeChannels(dto.getValidChannels()));
        c.setCouponCode(normalizeCoupon(companyId, c.getId(), dto.getCouponCode()));
        if (c.getCampaignType() == CampaignType.BASKET
                && (dto.getConditions() == null || dto.getConditions().stream().noneMatch(cd -> cd.getMinAmount() != null))) {
            throw new BusinessRuleViolationException("BASKET türü kampanya için en az bir koşulda Min. Sepet Tutarı zorunludur.");
        }
        if (c.getCampaignType() == CampaignType.PROMOTION
                && (dto.getRewards() == null || dto.getRewards().stream().noneMatch(r -> r.getGiftProductId() != null))) {
            throw new BusinessRuleViolationException("PROMOTION türü kampanya için en az bir ödülde Hediye Ürün zorunludur.");
        }
    }

    private void replaceConditions(Campaign c, List<CampaignConditionDto> conditions) {
        c.getConditions().clear();
        if (conditions == null) {
            return;
        }
        for (CampaignConditionDto d : conditions) {
            CampaignCondition cond = new CampaignCondition();
            cond.setMinAmount(d.getMinAmount());
            cond.setMinQuantity(d.getMinQuantity());
            cond.setTargetCustomerGroupId(d.getTargetCustomerGroupId());
            cond.setTargetCategoryId(d.getTargetCategoryId());
            cond.setTargetProductId(d.getTargetProductId());
            cond.setTargetCustomerId(d.getTargetCustomerId());
            cond.setTriggerByOtherLine(d.getTriggerByOtherLine() != null && d.getTriggerByOtherLine());
            c.addCondition(cond);
        }
    }

    private void replaceRewards(Campaign c, List<CampaignRewardDto> rewards) {
        c.getRewards().clear();
        if (rewards == null) {
            return;
        }
        for (CampaignRewardDto d : rewards) {
            if (d.getDiscountRate() == null && d.getDiscountAmount() == null && d.getGiftProductId() == null) {
                throw new BusinessRuleViolationException("Her ödülde en az bir alan (oran/tutar/hediye ürün) dolu olmalıdır.");
            }
            // bkz. test.md WARNING-1 / CRITICAL-1 - no-op / negatif ödül yazma anında reddedilir:
            // negatif ya da %100'ü aşan oran, negatif tutar KABUL EDİLMEZ (aksi halde motorda
            // hiçbir indirim üretmeyen bir kampanya, aynı kapsamdaki geçerli kampanyaları gölgeler).
            if (d.getDiscountRate() != null
                    && (d.getDiscountRate().signum() <= 0 || d.getDiscountRate().compareTo(new java.math.BigDecimal("100")) > 0)) {
                throw new BusinessRuleViolationException(
                        "İndirim oranı 0'dan büyük ve 100'den küçük/eşit olmalıdır (girilen: " + d.getDiscountRate() + ").");
            }
            if (d.getDiscountAmount() != null && d.getDiscountAmount().signum() <= 0) {
                throw new BusinessRuleViolationException(
                        "İndirim tutarı 0'dan büyük olmalıdır (girilen: " + d.getDiscountAmount() + ").");
            }
            if (d.getGiftProductId() != null && d.getGiftQuantity() != null && d.getGiftQuantity().signum() <= 0) {
                throw new BusinessRuleViolationException("Hediye miktarı 0'dan büyük olmalıdır.");
            }
            CampaignReward r = new CampaignReward();
            r.setDiscountRate(d.getDiscountRate());
            r.setDiscountAmount(d.getDiscountAmount());
            r.setGiftProductId(d.getGiftProductId());
            r.setGiftQuantity(d.getGiftQuantity());
            c.addReward(r);
        }
    }

    private CampaignDto toDto(Campaign c, boolean withDetails) {
        CampaignDto d = new CampaignDto();
        d.setId(c.getId());
        d.setCode(c.getCode());
        d.setName(c.getName());
        d.setCampaignType(c.getCampaignType().name());
        d.setStartDate(c.getStartDate());
        d.setEndDate(c.getEndDate());
        d.setPriority(c.getPriority());
        d.setIsStackable(c.getIsStackable());
        d.setIsActive(c.getIsActive());
        d.setMaxUsageLimit(c.getMaxUsageLimit());
        d.setValidChannels(c.getValidChannels());
        d.setCouponCode(c.getCouponCode());
        d.setCurrentUsageCount(c.getCurrentUsageCount());
        if (withDetails) {
            List<CampaignConditionDto> conds = new ArrayList<>();
            for (CampaignCondition cond : c.getConditions()) {
                CampaignConditionDto cd = new CampaignConditionDto();
                cd.setId(cond.getId());
                cd.setMinAmount(cond.getMinAmount());
                cd.setMinQuantity(cond.getMinQuantity());
                cd.setTargetCustomerGroupId(cond.getTargetCustomerGroupId());
                if (cond.getTargetCustomerGroupId() != null) {
                    partyGroupRepository.findById(cond.getTargetCustomerGroupId())
                            .map(PartyGroup::getName).ifPresent(cd::setTargetCustomerGroupName);
                }
                cd.setTargetCategoryId(cond.getTargetCategoryId());
                if (cond.getTargetCategoryId() != null) {
                    categoryRepository.findById(cond.getTargetCategoryId())
                            .map(Category::getName).ifPresent(cd::setTargetCategoryName);
                }
                cd.setTargetProductId(cond.getTargetProductId());
                if (cond.getTargetProductId() != null) {
                    productRepository.findById(cond.getTargetProductId())
                            .map(Product::getProductName).ifPresent(cd::setTargetProductName);
                }
                cd.setTargetCustomerId(cond.getTargetCustomerId());
                if (cond.getTargetCustomerId() != null) {
                    customerRepository.findById(cond.getTargetCustomerId())
                            .map(com.serp.domain.sales.Customer::getCompanyName).ifPresent(cd::setTargetCustomerName);
                }
                cd.setTriggerByOtherLine(cond.getTriggerByOtherLine());
                conds.add(cd);
            }
            d.setConditions(conds);

            List<CampaignRewardDto> rews = new ArrayList<>();
            for (CampaignReward r : c.getRewards()) {
                CampaignRewardDto rd = new CampaignRewardDto();
                rd.setId(r.getId());
                rd.setDiscountRate(r.getDiscountRate());
                rd.setDiscountAmount(r.getDiscountAmount());
                rd.setGiftProductId(r.getGiftProductId());
                if (r.getGiftProductId() != null) {
                    productRepository.findById(r.getGiftProductId())
                            .map(Product::getProductName).ifPresent(rd::setGiftProductName);
                }
                rd.setGiftQuantity(r.getGiftQuantity());
                rews.add(rd);
            }
            d.setRewards(rews);
        }
        return d;
    }

    /**
     * bkz. PROGRESS madde 158 (kullanıcı direktifi) — "Kampanya Kodu" elle girilmez; yeni kayıtta
     * otomatik benzersiz kod üretilir ({@code KMP-{yıl}-{6 hane}}). İstemci bir kod gönderirse
     * (dış sistem / içe aktarma) o korunur; güncellemede mevcut kod korunur.
     */
    private String resolveCode(Long companyId, CampaignDto dto, String existing) {
        if (dto.getCode() != null && !dto.getCode().isBlank()) {
            return dto.getCode().trim().toUpperCase();
        }
        if (existing != null && !existing.isBlank()) {
            return existing;
        }
        String prefix = "KMP-" + java.time.Year.now().getValue() + "-";
        long base = campaignRepository.countByCompanyIdAndCodeStartingWith(companyId, prefix);
        for (int i = 1; i <= 100000; i++) {
            String candidate = prefix + String.format("%06d", base + i);
            if (!campaignRepository.existsByCompanyIdAndCodeAndIsDeletedFalse(companyId, candidate)) {
                return candidate;
            }
        }
        throw new BusinessRuleViolationException("Kampanya kodu üretilemedi.");
    }

    private static String req(String v, String field) {
        if (v == null || v.isBlank()) {
            throw new BusinessRuleViolationException(field + " zorunludur.");
        }
        return v.trim();
    }
}
