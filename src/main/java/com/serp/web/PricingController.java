package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.pricing.PricingEngine;
import com.serp.web.dto.pricing.PricingDtos.CalculateRequest;
import com.serp.web.dto.pricing.PricingDtos.CalculateResponse;
import com.serp.web.dto.pricing.PricingDtos.LineInput;
import com.serp.web.dto.pricing.PricingDtos.LineResult;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 126 - Pricing & Contract Engine, spec §9 API. Fiyat hesabının TEK NİHAİ
 * OTORİTESİ (RULE-001) - frontend yalnızca sonucu gösterir. Tüm sorgular {@code companyId}
 * (JWT'den) ile izole edilir.
 */
@RestController
@RequestMapping("/api/v1/pricing")
public class PricingController {

    private final PricingEngine pricingEngine;

    public PricingController(PricingEngine pricingEngine) {
        this.pricingEngine = pricingEngine;
    }

    /** spec §9 - POST /api/v1/pricing/calculate : tek satır fiyat hesapla. */
    @PostMapping("/calculate")
    public LineResult calculate(@RequestBody LineInput line) {
        // bkz. PROGRESS madde 131 (test.md BUG-02) - girdi doğrulaması: eksik productId → 400
        // (eskiden findById(null) → IllegalArgumentException → 500).
        if (line == null || line.getProductId() == null) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Fiyat hesabı için ürün (productId) zorunludur.");
        }
        return pricingEngine.calculate(CurrentUser.get().companyId(), line);
    }

    /** spec §9 - POST /api/v1/pricing/calculate-batch : belge geneli toplu satır fiyatı (performans). */
    @PostMapping("/calculate-batch")
    public CalculateResponse calculateBatch(@RequestBody CalculateRequest request) {
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new com.serp.service.BusinessRuleViolationException("En az bir satır (lines) gönderilmelidir.");
        }
        for (LineInput l : request.getLines()) {
            if (l == null || l.getProductId() == null) {
                throw new com.serp.service.BusinessRuleViolationException(
                        "Her satırda ürün (productId) zorunludur.");
            }
        }
        return pricingEngine.calculateBatch(CurrentUser.get().companyId(), request);
    }
}
