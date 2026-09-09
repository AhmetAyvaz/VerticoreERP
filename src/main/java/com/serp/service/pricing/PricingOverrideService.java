package com.serp.service.pricing;

import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.PricingAuditLog;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.repository.PricingAuditLogRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.UserPermissionService;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 126 FAZ 6 (spec §7) + <b>madde 131</b> - "Manuel Fiyat Override, Audit Log
 * ve Belge Entegrasyonu".
 *
 * <p><b>madde 131 (test.md BUG-01 / LOGIC-01 / LOGIC-02):</b> {@link #reconcileLine} artık her
 * belge satırı kaydında (Teklif/Sipariş/Fatura/İrsaliye→Fatura/POS) {@link DocumentPricingService}
 * tarafından çağrılır - fiyatın TEK NİHAİ OTORİTESİ backend {@link PricingEngine}'dir (RULE-001).
 * Akış:
 * <ol>
 *   <li>Motor satır için referans (sözleşme/liste/ürün kartı) net birim fiyatını çözer.</li>
 *   <li>İstemci fiyat göndermediyse ya da motor fiyatıyla aynıysa → motor fiyatı yazılır.</li>
 *   <li>İstemci farklı fiyat istiyorsa (drift):
 *     <ul>
 *       <li>Referans kaynağı COMMERCIAL_AGREEMENT/PRICE_LIST ise → gerekçe + {@code
 *           CAN_OVERRIDE_CONTRACT_PRICE} yetkisi zorunlu;</li>
 *       <li>Girilen fiyat ürün kartı minimumunun altındaysa → gerekçe + {@code
 *           CAN_SELL_BELOW_MIN_PRICE} yetkisi zorunlu;</li>
 *       <li>Yalnızca ürün kartı fiyatından sapma (aktif sözleşme/liste YOK, min fiyat üstünde) →
 *           satıcının normal fiyat inisiyatifi, serbest.</li>
 *     </ul>
 *   </li>
 *   <li>Motor {@code validationAction == BLOCKED} ve motor fiyatı kullanılıyorsa → 409.</li>
 * </ol>
 * Denetim izi {@link #recordOverrideAudit} ile belge KAYDEDİLDİKTEN sonra ({@code documentId}
 * belliyken) düşülür.
 */
@Service
public class PricingOverrideService {

    public static final String PERM_OVERRIDE_CONTRACT = "CAN_OVERRIDE_CONTRACT_PRICE";
    public static final String PERM_SELL_BELOW_MIN = "CAN_SELL_BELOW_MIN_PRICE";

    private final PricingEngine pricingEngine;
    private final UserPermissionService userPermissionService;
    private final PricingAuditLogRepository auditLogRepository;
    private final ProductRepository productRepository;

    public PricingOverrideService(
            PricingEngine pricingEngine,
            UserPermissionService userPermissionService,
            PricingAuditLogRepository auditLogRepository,
            ProductRepository productRepository) {
        this.pricingEngine = pricingEngine;
        this.userPermissionService = userPermissionService;
        this.auditLogRepository = auditLogRepository;
        this.productRepository = productRepository;
    }

    /** bkz. sınıf yorumu - bir belge satırı için nihai fiyatlandırma. Yetki ihlalinde 409. */
    public LinePricing reconcileLine(OverrideCheck c) {
        LineResult ref = safeReference(c);
        if (ref == null) {
            // Motor çözemedi (AMBIGUOUS/CONFLICTING vb.) - istemci fiyatı korunur, snapshot yok.
            return LinePricing.passthrough(c.enteredUnitPrice);
        }
        BigDecimal refNet = ref.getNetUnitPrice();
        boolean clientProvided = c.enteredUnitPrice != null && c.enteredUnitPrice.signum() >= 0;
        boolean drift = clientProvided && c.enteredUnitPrice.compareTo(refNet) != 0;
        boolean contractSource = "COMMERCIAL_AGREEMENT".equals(ref.getPriceSourceType())
                || "PRICE_LIST".equals(ref.getPriceSourceType());

        if (!drift) {
            if ("BLOCKED".equals(ref.getValidationAction())) {
                throw new BusinessRuleViolationException("Fiyat validasyonu satırı engelledi: "
                        + String.join(" ", ref.getValidationMessages()));
            }
            return LinePricing.fromEngine(ref, refNet, false);
        }

        Product product = productRepository.findById(c.productId).orElse(null);
        BigDecimal minPrice = product == null ? null
                : (c.priceType == PriceType.SALES ? product.getMinimumSalePrice() : product.getMinimumPurchasePrice());
        boolean belowMin = minPrice != null && minPrice.signum() > 0
                && c.enteredUnitPrice.compareTo(minPrice) < 0;

        // bkz. PROGRESS madde 131 (test.md BUG-01 / LOGIC-01) - istemci BİLİNÇLİ bir override
        // niyeti (explicitOverride bayrağı VEYA gerekçe metni) bildirmediyse:
        //   • Sözleşme/Fiyat Listesi kaynaklı fiyat VEYA min-fiyat altı → motorun çözdüğü
        //     fiyata SESSİZCE snap edilir (RULE-001: nihai otorite sunucudur; kullanıcı
        //     sözleşme fiyatını "bilmeden" yanlış girmiş sayılır).
        //   • Düz ÜRÜN KARTI sapması → serbest (kart fiyatı yalnızca bir varsayılandır);
        //     istemci fiyatı korunur.
        boolean overrideIntent = Boolean.TRUE.equals(c.explicitOverrideFlag)
                || (c.reason != null && !c.reason.isBlank());
        if (!overrideIntent) {
            if (contractSource || belowMin) {
                if ("BLOCKED".equals(ref.getValidationAction())) {
                    throw new BusinessRuleViolationException("Fiyat validasyonu satırı engelledi: "
                            + String.join(" ", ref.getValidationMessages()));
                }
                return LinePricing.fromEngine(ref, refNet, false);
            }
            // düz ürün-kartı sapması: istemci fiyatı aynen korunur (kart fiyatı yalnızca
            // varsayılandır; motor dikte etmez, snapshot yazılmaz).
            return LinePricing.passthrough(c.enteredUnitPrice);
        }

        if (contractSource || belowMin) {
            if (c.reason == null || c.reason.isBlank()) {
                throw new BusinessRuleViolationException(
                        (contractSource
                                ? "Sözleşme/fiyat listesi fiyatını (" + strip(refNet) + ") değiştirmek"
                                : "Ürün minimum fiyatının (" + strip(minPrice) + ") altında satır kaydetmek")
                                + " için gerekçe zorunludur (ürün id=" + c.productId + ").");
            }
            if (contractSource && !userPermissionService.hasPermission(c.userId, PERM_OVERRIDE_CONTRACT)) {
                throw new BusinessRuleViolationException("Sözleşme/fiyat listesi kaynaklı birim fiyatı elle "
                        + "değiştirme yetkiniz yok (CAN_OVERRIDE_CONTRACT_PRICE). Sözleşme fiyatı: " + strip(refNet));
            }
            if (belowMin && !userPermissionService.hasPermission(c.userId, PERM_SELL_BELOW_MIN)) {
                throw new BusinessRuleViolationException("Ürün minimum fiyatının altında satır kaydetme yetkiniz "
                        + "yok (CAN_SELL_BELOW_MIN_PRICE). Minimum: " + strip(minPrice));
            }
        }
        return LinePricing.overridden(ref, c.enteredUnitPrice);
    }

    /** Belge KAYDEDİLDİKTEN sonra ({@code documentId} belliyken) override iz kaydı düşer.
     * Yalnızca gerçek bir sapma varsa ve daha önce aynı kayıt yoksa yazar (spam önleme). */
    @Transactional
    public void recordOverrideAudit(OverrideCheck c) {
        LineResult ref = safeReference(c);
        BigDecimal refNet = ref != null ? ref.getNetUnitPrice() : null;
        boolean drift = refNet != null && c.enteredUnitPrice != null
                && c.enteredUnitPrice.compareTo(refNet) != 0;
        // bkz. PROGRESS madde 131 - override BİLİNÇLİ (bayrak veya gerekçe) değilse fiyat
        // {@link #reconcileLine}'da sunucu fiyatına SNAP edilmiştir; bu bir override değildir,
        // iz kaydı YAZILMAZ (sahte "override" satırları önlenir).
        boolean overrideIntent = Boolean.TRUE.equals(c.explicitOverrideFlag)
                || (c.reason != null && !c.reason.isBlank());
        if (!drift || !overrideIntent) {
            return;
        }
        if (isDuplicate(c, refNet)) {
            return;
        }
        PricingAuditLog log = new PricingAuditLog();
        log.setCompanyId(c.companyId);
        log.setDocumentType(c.documentType);
        log.setDocumentId(c.documentId);
        log.setLineId(c.lineId);
        log.setUserId(c.userId);
        log.setOriginalPrice(refNet);
        log.setOverriddenPrice(c.enteredUnitPrice);
        log.setReason(c.reason);
        log.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(log);
    }

    /** bkz. eski akış (madde 126) - yalnızca yetki/gerekçe doğrulaması + iz kaydı, fiyat DÖNMEZ.
     * madde 131 sonrası {@link SalesInvoiceController} de {@link #reconcileLine} kullanır; bu
     * metod {@code isPriceOverridden} işaretli satırlar için post-save iz kaydına indirgendi. */
    @Transactional
    public void evaluateLine(OverrideCheck c) {
        reconcileLine(c); // yetki/gerekçe doğrulaması (409 fırlatabilir)
        recordOverrideAudit(c);
    }

    private LineResult safeReference(OverrideCheck c) {
        // bkz. PROGRESS madde 155 FAZ 9 — silinmiş/eksik/başka-şirket ürünlü satır için motoru HİÇ
        // çağırma: PricingEngine.calculate @Transactional olduğundan fırlattığı istisna dış YAZMA
        // tx'ini "rollback-only" işaretler → belge kaydı opak UnexpectedRollbackException ile patlar.
        if (c.productId == null
                || productRepository.findById(c.productId)
                        .filter(p -> c.companyId.equals(p.getCompanyId()) && !Boolean.TRUE.equals(p.getIsDeleted()))
                        .isEmpty()) {
            return null;
        }
        LineInput in = new LineInput();
        in.setProductId(c.productId);
        in.setQuantity(c.quantity);
        in.setUnit(c.unit);
        in.setPartyType(c.partyType);
        in.setPartyId(c.partyId);
        in.setPriceType(c.priceType.name());
        in.setDocumentDate(c.documentDate);
        in.setTargetCurrency(c.targetCurrency);
        try {
            return pricingEngine.calculate(c.companyId, in);
        } catch (RuntimeException resolutionFailed) {
            return null;
        }
    }

    private boolean isDuplicate(OverrideCheck c, BigDecimal refPrice) {
        return auditLogRepository
                .findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(c.companyId, c.documentType, c.documentId)
                .stream()
                .anyMatch(l -> eq(l.getOverriddenPrice(), c.enteredUnitPrice)
                        && eq(l.getOriginalPrice(), refPrice)
                        && java.util.Objects.equals(l.getReason(), c.reason));
    }

    private static boolean eq(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.compareTo(b) == 0;
    }

    private static String strip(BigDecimal v) {
        return v == null ? "-" : v.stripTrailingZeros().toPlainString();
    }

    /** {@link #reconcileLine} sonucu - belge satırına yazılacak nihai fiyatlandırma. */
    public static final class LinePricing {
        public final BigDecimal finalUnitPrice;
        public final BigDecimal baseUnitPrice;
        public final String priceSourceType;
        public final Long agreementId;
        public final Integer agreementVersion;
        public final Long priceRuleId;
        public final Long priceSourceId;
        public final String pricingCurrency;
        public final BigDecimal exchangeRate;
        public final String pricingSnapshot;
        public final boolean overridden;
        /** Motor bir referans fiyat çözebildi mi (false = passthrough, snapshot yok). */
        public final boolean resolved;
        /** bkz. PROGRESS madde 143 - CampaignEngine bu satıra bir kampanya uyguladıysa. */
        public final Long appliedCampaignId;
        /** bkz. PROGRESS madde 155 FAZ 8 — anlaşma/liste YÜZDE iskontoları (İSK 1/2/3 %),
         *  birim fiyata gömülmez. {@code baseUnitPrice} liste fiyatı olarak kalır. */
        public final BigDecimal discountRate1;
        public final BigDecimal discountRate2;
        public final BigDecimal discountRate3;
        /** TUTAR tipli anlaşma iskontosunun birim başına toplamı. */
        public final BigDecimal discountAmountPerUnit;

        private LinePricing(BigDecimal finalUnitPrice, BigDecimal baseUnitPrice, String priceSourceType,
                Long agreementId, Integer agreementVersion, Long priceRuleId, Long priceSourceId,
                String pricingCurrency, BigDecimal exchangeRate, String pricingSnapshot,
                boolean overridden, boolean resolved, Long appliedCampaignId,
                BigDecimal discountRate1, BigDecimal discountRate2, BigDecimal discountRate3,
                BigDecimal discountAmountPerUnit) {
            this.finalUnitPrice = finalUnitPrice;
            this.baseUnitPrice = baseUnitPrice;
            this.priceSourceType = priceSourceType;
            this.agreementId = agreementId;
            this.agreementVersion = agreementVersion;
            this.priceRuleId = priceRuleId;
            this.priceSourceId = priceSourceId;
            this.pricingCurrency = pricingCurrency;
            this.exchangeRate = exchangeRate;
            this.pricingSnapshot = pricingSnapshot;
            this.overridden = overridden;
            this.resolved = resolved;
            this.appliedCampaignId = appliedCampaignId;
            this.discountRate1 = discountRate1;
            this.discountRate2 = discountRate2;
            this.discountRate3 = discountRate3;
            this.discountAmountPerUnit = discountAmountPerUnit;
        }

        /** Motor anlaşma/liste yüzde iskontosu çözdü mü (split-model uygulanmalı mı). */
        public boolean hasEngineDiscounts() {
            return discountRate1 != null || discountRate2 != null || discountRate3 != null
                    || (discountAmountPerUnit != null && discountAmountPerUnit.signum() > 0);
        }

        static LinePricing passthrough(BigDecimal clientPrice) {
            return new LinePricing(clientPrice, null, null, null, null, null, null, null, null, null, false, false, null,
                    null, null, null, null);
        }

        static LinePricing fromEngine(LineResult r, BigDecimal net, boolean overridden) {
            return new LinePricing(net, r.getBaseUnitPrice(), r.getPriceSourceType(),
                    r.getAgreementId(), r.getAgreementVersion(), r.getPriceRuleId(), r.getPriceSourceId(),
                    r.getCurrency(), r.getExchangeRate(), r.getPricingSnapshot(), overridden, true, r.getAppliedCampaignId(),
                    r.getDiscountRate1(), r.getDiscountRate2(), r.getDiscountRate3(), r.getDiscountAmountPerUnit());
        }

        static LinePricing overridden(LineResult r, BigDecimal entered) {
            return new LinePricing(entered, r.getBaseUnitPrice(), "MANUAL_OVERRIDE",
                    r.getAgreementId(), r.getAgreementVersion(), r.getPriceRuleId(), r.getPriceSourceId(),
                    r.getCurrency(), r.getExchangeRate(), r.getPricingSnapshot(), true, true, r.getAppliedCampaignId(),
                    null, null, null, null);
        }
    }

    /** Bir belge satırı için override değerlendirme girdisi. */
    public static final class OverrideCheck {
        public Long companyId;
        public Long userId;
        public String documentType;
        public Long documentId;
        public Long lineId;
        public Long productId;
        public BigDecimal quantity;
        public String unit;
        public String partyType;
        public Long partyId;
        public PriceType priceType;
        public LocalDate documentDate;
        public String targetCurrency;
        public BigDecimal enteredUnitPrice;
        public String reason;
        public Boolean explicitOverrideFlag;
    }
}
