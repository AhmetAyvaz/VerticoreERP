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
 * bkz. PROGRESS madde 126 FAZ 6 - spec §7 "Manuel Fiyat Override ve Audit Log".
 *
 * <p>Kullanıcı sözleşmenin/fiyat listesinin getirdiği birim fiyatı belge satırında elle
 * değiştirdiğinde:
 * <ol>
 *   <li>Fiyatın <b>otoritesi</b> yine backend {@link PricingEngine}'dir (RULE-001) - motor
 *       satır için referans (sözleşme/liste/kart) fiyatını YENİDEN çözer; girilen fiyatla
 *       kıyaslanır.</li>
 *   <li>Gerçek bir sapma varsa gerekçe zorunludur.</li>
 *   <li>Referans kaynağı COMMERCIAL_AGREEMENT/PRICE_LIST ise {@code CAN_OVERRIDE_CONTRACT_PRICE},
 *       girilen fiyat ürün kartı minimumunun altındaysa {@code CAN_SELL_BELOW_MIN_PRICE} yetkisi
 *       aranır (ADMIN kod düzeyinde fail-open - {@link UserPermissionService}). Yetki yoksa
 *       {@link BusinessRuleViolationException} (HTTP 409).</li>
 *   <li>{@code pricing_audit_logs}'a kırılmaz iz kaydı düşülür (document_id, line_id, user_id,
 *       original_price, overridden_price, reason, timestamp).</li>
 * </ol>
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

    /** Bir belge satırının manuel fiyat değişikliğini değerlendirir; yetkiliyse audit log
     * yazar, değilse istisna fırlatır. Sapma yoksa hiçbir şey yapmaz (no-op). */
    @Transactional
    public void evaluateLine(OverrideCheck c) {
        LineResult reference = safeReference(c);
        BigDecimal refPrice = reference != null ? reference.getNetUnitPrice() : null;
        String refSource = reference != null ? reference.getPriceSourceType() : null;

        boolean drift = refPrice != null && c.enteredUnitPrice != null
                && c.enteredUnitPrice.compareTo(refPrice) != 0;
        if (!Boolean.TRUE.equals(c.explicitOverrideFlag) && !drift) {
            return; // gerçek bir override yok
        }
        if (!drift) {
            return; // bayrak set ama fiyat referansla aynı - iz kaydına gerek yok
        }

        if (c.reason == null || c.reason.isBlank()) {
            throw new BusinessRuleViolationException(
                    "Manuel fiyat değişikliği için gerekçe zorunludur (ürün id=" + c.productId + ").");
        }

        Product product = productRepository.findById(c.productId).orElse(null);
        boolean overridingContract = "COMMERCIAL_AGREEMENT".equals(refSource) || "PRICE_LIST".equals(refSource);
        BigDecimal minPrice = product == null ? null
                : (c.priceType == PriceType.SALES ? product.getMinimumSalePrice() : product.getMinimumPurchasePrice());
        boolean belowMin = minPrice != null && minPrice.signum() > 0
                && c.enteredUnitPrice != null && c.enteredUnitPrice.compareTo(minPrice) < 0;

        if (overridingContract && !userPermissionService.hasPermission(c.userId, PERM_OVERRIDE_CONTRACT)) {
            throw new BusinessRuleViolationException(
                    "Sözleşme/fiyat listesi kaynaklı birim fiyatı elle değiştirme yetkiniz yok "
                            + "(CAN_OVERRIDE_CONTRACT_PRICE). Sözleşme fiyatı: " + strip(refPrice));
        }
        if (belowMin && !userPermissionService.hasPermission(c.userId, PERM_SELL_BELOW_MIN)) {
            throw new BusinessRuleViolationException(
                    "Ürün minimum fiyatının altında satır kaydetme yetkiniz yok "
                            + "(CAN_SELL_BELOW_MIN_PRICE). Minimum: " + strip(minPrice));
        }

        if (isDuplicate(c, refPrice)) {
            return; // aynı belge için aynı (orijinal, override, gerekçe) zaten kayıtlı - spam önleme
        }

        PricingAuditLog log = new PricingAuditLog();
        log.setCompanyId(c.companyId);
        log.setDocumentType(c.documentType);
        log.setDocumentId(c.documentId);
        log.setLineId(c.lineId);
        log.setUserId(c.userId);
        log.setOriginalPrice(refPrice);
        log.setOverriddenPrice(c.enteredUnitPrice);
        log.setReason(c.reason);
        log.setCreatedAt(LocalDateTime.now());
        auditLogRepository.save(log);
    }

    private LineResult safeReference(OverrideCheck c) {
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
            // AMBIGUOUS/CONFLICTING vb. - referans belirlenemiyorsa iz kaydı orijinal=null ile
            // yine de düşülür (kullanıcı belirsiz bir kuralı elle çözmüş sayılır).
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
