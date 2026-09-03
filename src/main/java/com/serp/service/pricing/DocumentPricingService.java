package com.serp.service.pricing;

import com.serp.domain.pricing.PricingEnums.PriceType;
import com.serp.service.SystemParameterService;
import com.serp.service.pricing.PricingOverrideService.LinePricing;
import com.serp.service.pricing.PricingOverrideService.OverrideCheck;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 131 (test.md BUG-01 / LOGIC-01 / GAP-03) - Pricing & Contract Engine'in
 * TÜM belge kayıt/güncelleme akışlarına (Teklif, Sipariş, Fatura, İrsaliye→Fatura, POS) tek
 * noktadan bağlanması. RULE-001: fiyatın nihai otoritesi backend motorudur; istemcinin
 * gönderdiği birim fiyat yalnızca yetkili bir override akışında (gerekçe + yetki + iz kaydı)
 * korunur, aksi halde motorun çözdüğü sözleşme/liste/kart fiyatı yazılır.
 *
 * <p>Ana anahtar: {@code PRICING_ENGINE_DOCUMENT_ENFORCEMENT} (varsayılan {@code true}).
 * {@code false} → eski davranış (istemci fiyatı aynen kabul) - acil kapatma / geçiş için.
 */
@Service
public class DocumentPricingService {

    public static final String PARAM_ENFORCE = "PRICING_ENGINE_DOCUMENT_ENFORCEMENT";

    private final PricingOverrideService pricingOverrideService;
    private final SystemParameterService systemParameterService;

    public DocumentPricingService(
            PricingOverrideService pricingOverrideService,
            SystemParameterService systemParameterService) {
        this.pricingOverrideService = pricingOverrideService;
        this.systemParameterService = systemParameterService;
    }

    public boolean enforced(Long companyId) {
        return systemParameterService.getBoolean(companyId, PARAM_ENFORCE, true);
    }

    /**
     * Bir belge satırı için motoru çözer, yetki/gerekçe kontrolünü yapar ve nihai fiyatlandırmayı
     * döner. Motor devre dışıysa istemci fiyatı aynen döner.
     */
    public LinePricing priceLine(Request r) {
        if (!enforced(r.companyId)) {
            return LinePricing.passthrough(r.clientUnitPrice);
        }
        OverrideCheck c = new OverrideCheck();
        c.companyId = r.companyId;
        c.userId = r.userId;
        c.documentType = r.documentType;
        c.documentId = r.documentId;
        c.lineId = r.lineId;
        c.productId = r.productId;
        c.quantity = r.quantity;
        c.unit = r.unit;
        c.partyType = r.partyType;
        c.partyId = r.partyId;
        c.priceType = r.priceType;
        c.documentDate = r.documentDate;
        c.targetCurrency = r.currency;
        c.enteredUnitPrice = r.clientUnitPrice;
        c.reason = r.overrideReason;
        c.explicitOverrideFlag = r.explicitOverride;
        return pricingOverrideService.reconcileLine(c);
    }

    /** Belge kaydedildikten sonra override iz kaydı (documentId + lineId belliyken). */
    public void audit(Request r) {
        if (!enforced(r.companyId)) {
            return;
        }
        OverrideCheck c = new OverrideCheck();
        c.companyId = r.companyId;
        c.userId = r.userId;
        c.documentType = r.documentType;
        c.documentId = r.documentId;
        c.lineId = r.lineId;
        c.productId = r.productId;
        c.quantity = r.quantity;
        c.unit = r.unit;
        c.partyType = r.partyType;
        c.partyId = r.partyId;
        c.priceType = r.priceType;
        c.documentDate = r.documentDate;
        c.targetCurrency = r.currency;
        c.enteredUnitPrice = r.clientUnitPrice;
        c.reason = r.overrideReason;
        c.explicitOverrideFlag = r.explicitOverride;
        pricingOverrideService.recordOverrideAudit(c);
    }

    /** Fluent istek nesnesi - servisler alanları doldurur. */
    public static final class Request {
        public Long companyId;
        public Long userId;
        public String documentType;
        public Long documentId;
        public Long lineId;
        public Long productId;
        public BigDecimal quantity;
        public String unit;
        public String partyType;   // CUSTOMER | SUPPLIER
        public Long partyId;
        public PriceType priceType; // SALES | PURCHASE
        public LocalDate documentDate;
        public String currency;
        public BigDecimal clientUnitPrice;
        public String overrideReason;
        public Boolean explicitOverride;

        public static Request of(Long companyId, Long userId, String documentType, PriceType priceType) {
            Request r = new Request();
            r.companyId = companyId;
            r.userId = userId;
            r.documentType = documentType;
            r.priceType = priceType;
            return r;
        }

        public Request party(String partyType, Long partyId) {
            this.partyType = partyType;
            this.partyId = partyId;
            return this;
        }

        public Request date(LocalDate d) {
            this.documentDate = d;
            return this;
        }

        public Request currency(String c) {
            this.currency = c;
            return this;
        }

        public Request line(Long documentId, Long lineId, Long productId, BigDecimal quantity, String unit) {
            this.documentId = documentId;
            this.lineId = lineId;
            this.productId = productId;
            this.quantity = quantity;
            this.unit = unit;
            return this;
        }

        public Request client(BigDecimal clientUnitPrice, String overrideReason, Boolean explicitOverride) {
            this.clientUnitPrice = clientUnitPrice;
            this.overrideReason = overrideReason;
            this.explicitOverride = explicitOverride;
            return this;
        }
    }
}
