package com.serp.service.pricing;

/**
 * bkz. PROGRESS madde 126 - Pricing Engine çözümleme hataları (spec §4.1).
 * <ul>
 *   <li>{@code AMBIGUOUS_PRICING_RULE}: hesaplama anında aynı spesifiklik + aynı priority'de
 *       birden fazla kural kaldı (deterministik seçim yapılamadı).</li>
 *   <li>{@code CONFLICTING_PRICING_RULE}: kayıt anında birebir aynı kapsam + cari + tarih aralığına
 *       sahip başka bir aktif kural mevcut.</li>
 * </ul>
 */
public class PricingResolutionException extends RuntimeException {

    public enum Code {
        AMBIGUOUS_PRICING_RULE,
        CONFLICTING_PRICING_RULE
    }

    private final Code code;

    public PricingResolutionException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code getCode() {
        return code;
    }
}
