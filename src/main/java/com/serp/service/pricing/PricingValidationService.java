package com.serp.service.pricing;

import com.serp.domain.inventory.Product;
import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.domain.pricing.PricingEnums.ValidationAction;
import com.serp.service.SystemParameterService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 126 - Pricing & Contract Engine, spec §6 (Validation Engine).
 *
 * <p>Hesaplanan net birim fiyat belgeye basılmadan ÖNCE:
 * <ol>
 *   <li><b>Minimum Fiyat:</b> {@code product.minimumSalePrice} / {@code minimumPurchasePrice}
 *       (hedef para birimine çevrilmez - fiyatlar aynı para biriminde kabul edilir; farklı
 *       para birimi çevrimi çağıran serviste yapılır ve buraya AYNI birimde gelir).</li>
 *   <li><b>Marj (zararına satış):</b> {@code (satış - maliyet)/maliyet < minimumMarginPercent}.
 *       Maliyet = ürünün son alış fiyatı ({@code purchasePrice}).</li>
 * </ol>
 * Aksiyon parametrik: {@code PRICING_MIN_PRICE_ACTION}, {@code PRICING_MARGIN_ACTION}
 * (ALLOWED | WARNING | BLOCKED, varsayılan WARNING).
 */
@Service
public class PricingValidationService {

    private final SystemParameterService systemParameterService;

    public PricingValidationService(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    public record Result(ValidationAction action, List<String> messages) {
        public static Result allowed() {
            return new Result(ValidationAction.ALLOWED, List.of());
        }
    }

    /**
     * @param netUnitPrice hesaplanan net birim fiyat (fiyat para birimi)
     * @param unitCost     birim maliyet (aynı para birimi) - marj kontrolü için; null ise marj atlanır
     */
    public Result validate(Long companyId, Product product, PriceType priceType, BigDecimal netUnitPrice, BigDecimal unitCost) {
        List<String> messages = new ArrayList<>();
        ValidationAction worst = ValidationAction.ALLOWED;

        // 1) Minimum fiyat
        BigDecimal minPrice = priceType == PriceType.SALES ? product.getMinimumSalePrice() : product.getMinimumPurchasePrice();
        if (minPrice != null && minPrice.signum() > 0 && netUnitPrice.compareTo(minPrice) < 0) {
            ValidationAction a = action(companyId, "PRICING_MIN_PRICE_ACTION");
            worst = worse(worst, a);
            messages.add(String.format(
                    "Net birim fiyat (%s) ürünün minimum %s fiyatının (%s) altında.",
                    strip(netUnitPrice), priceType == PriceType.SALES ? "satış" : "alış", strip(minPrice)));
        }

        // 2) Marj (yalnızca SATIŞ + maliyet biliniyorsa)
        BigDecimal minMargin = product.getMinimumMarginPercent();
        if (priceType == PriceType.SALES
                && minMargin != null
                && minMargin.signum() > 0
                && unitCost != null
                && unitCost.signum() > 0) {
            BigDecimal marginPct = netUnitPrice.subtract(unitCost)
                    .divide(unitCost, 6, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100"));
            if (marginPct.compareTo(minMargin) < 0) {
                ValidationAction a = action(companyId, "PRICING_MARGIN_ACTION");
                worst = worse(worst, a);
                messages.add(String.format(
                        "Kâr marjı (%%%s) minimum marjın (%%%s) altında - maliyet: %s.",
                        strip(marginPct), strip(minMargin), strip(unitCost)));
            }
        }

        return new Result(worst, messages);
    }

    private ValidationAction action(Long companyId, String paramKey) {
        String raw = systemParameterService.getString(companyId, paramKey, "WARNING");
        try {
            return ValidationAction.valueOf(raw.trim().toUpperCase());
        } catch (RuntimeException e) {
            return ValidationAction.WARNING;
        }
    }

    /** BLOCKED > WARNING > ALLOWED - en katı olan kazanır. */
    private static ValidationAction worse(ValidationAction a, ValidationAction b) {
        if (a == ValidationAction.BLOCKED || b == ValidationAction.BLOCKED) {
            return ValidationAction.BLOCKED;
        }
        if (a == ValidationAction.WARNING || b == ValidationAction.WARNING) {
            return ValidationAction.WARNING;
        }
        return ValidationAction.ALLOWED;
    }

    private static String strip(BigDecimal v) {
        return v == null ? "-" : v.stripTrailingZeros().toPlainString();
    }
}
