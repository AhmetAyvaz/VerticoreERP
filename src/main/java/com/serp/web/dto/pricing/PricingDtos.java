package com.serp.web.dto.pricing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 126 FAZ 3 - Pricing Engine giriş/çıkış DTO'ları (spec §5/§9). */
public final class PricingDtos {

    private PricingDtos() {}

    /** POST /api/v1/pricing/calculate-batch gövdesi. */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class CalculateRequest {
        private List<LineInput> lines = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class LineInput {
        /** İstemci tarafı satır anahtarı - sonuçta aynen döner (eşleştirme için). */
        private String lineRef;
        private Long productId;
        private BigDecimal quantity;
        /** Ekrandaki birim (null = ürünün ana birimi). */
        private String unit;
        /** CUSTOMER | SUPPLIER */
        private String partyType;
        private Long partyId;
        /** SALES | PURCHASE */
        private String priceType;
        private LocalDate documentDate;
        /** Sonucun isteneceği para birimi (null = ürün/liste para birimi ya da TRY). */
        private String targetCurrency;
        /** spec §4.4 - Bedelsiz/Numune: fiyat 0, min fiyat/marj by-pass. */
        private Boolean isFreeOfCharge;
        /** spec §7 - kullanıcı elle fiyat girdiyse (override). */
        private BigDecimal manualUnitPrice;
        private String overrideReason;
        /** bkz. Faz S / S1d - POS | SALES_ORDER | B2B | B2C | MARKETPLACE (null = ERP satış siparişi). */
        private String channel;
        /** bkz. Faz S / S1d - müşterinin girdiği kupon kodu (kuponlu kampanyaları açar). */
        private String couponCode;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class CalculateResponse {
        private List<LineResult> lines = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class LineResult {
        private String lineRef;
        private Long productId;
        /** İskonto öncesi birim fiyat (hedef birim + hedef para birimi). */
        private BigDecimal baseUnitPrice;
        /** Yuvarlanmamış hassas net birim fiyat (spec §4.3 raw_unit_price). */
        private BigDecimal rawUnitPrice;
        /** Parametrik yuvarlama uygulanmış net birim fiyat (spec §4.3 final_unit_price). */
        private BigDecimal netUnitPrice;
        /** bkz. PROGRESS madde 155 FAZ 8 — anlaşma/liste YÜZDE iskontoları öncelik sırasıyla;
         *  belge satırının İSK 1/2/3 % alanlarına yazılır (birim fiyata GÖMÜLMEZ, baseUnitPrice
         *  liste fiyatı olarak kalır). İkinci/üçüncü boşsa null. */
        private BigDecimal discountRate1;
        private BigDecimal discountRate2;
        private BigDecimal discountRate3;
        /** TUTAR tipli anlaşma iskontolarının birim başına toplamı → belge satırı İSK TL alanı. */
        private BigDecimal discountAmountPerUnit;
        private String currency;
        private BigDecimal exchangeRate;
        /** COMMERCIAL_AGREEMENT | PRICE_LIST | PRODUCT_CARD | MANUAL_OVERRIDE */
        private String priceSourceType;
        private Long priceSourceId;
        private Long priceRuleId;
        private Long agreementId;
        private Integer agreementVersion;
        private String appliedRuleSummary;
        /** spec §5 - belge satırında saklanacak ham JSON snapshot. */
        private String pricingSnapshot;
        private List<Adjustment> adjustments = new ArrayList<>();
        /** ALLOWED | WARNING | BLOCKED */
        private String validationAction;
        private List<String> validationMessages = new ArrayList<>();
        private List<Badge> badges = new ArrayList<>();
        /** bkz. PROGRESS madde 143 - CampaignEngine (additive post-processing) bu satıra bir
         * kampanya uyguladıysa doldurulur; kayıt anında InvoiceItem.appliedCampaignId'ye yazılır. */
        private Long appliedCampaignId;
        /** bkz. PROGRESS madde 143 FAZ 4 - bu, bir hediye ürün kampanyasının ürettiği SENTETİK
         * bedelsiz satırdır (net 0). Frontend bunu yeşil arka planlı, fiyatı kilitli yeni bir
         * kalem olarak ekler; kayıt anında InvoiceItem.isPromotionalGift=true yazılır. */
        private Boolean isPromotionalGift;
        /** Hediye satırını tetikleyen kaynak satırın {@code lineRef}'i (izlenebilirlik). */
        private String giftSourceLineRef;
        /** Hediye ürünün stoğu istenen hediye miktarından AZ ise true - frontend 3 seçenekli
         * modalı ({Muadil / Ekstra % İndirim / Rezerve}) bu bayrağa göre açar. */
        private Boolean giftStockShort;
    }

    /** spec §5 pricing_snapshot.adjustments[] */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Adjustment {
        private String type;      // AGREEMENT_DISCOUNT | QUANTITY_TIER_DISCOUNT | DISCOUNT_AMOUNT | ...
        private BigDecimal rate;  // yüzde (varsa)
        private BigDecimal amount; // birim başına düşülen tutar
        private Integer order;

        public Adjustment(String type, BigDecimal rate, BigDecimal amount, Integer order) {
            this.type = type;
            this.rate = rate;
            this.amount = amount;
            this.order = order;
        }
    }

    /** spec §2 - satır içi rozet ({text, color, tooltip}). */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Badge {
        private String text;
        private String color;   // green | purple | blue
        private String tooltip;

        public Badge(String text, String color, String tooltip) {
            this.text = text;
            this.color = color;
            this.tooltip = tooltip;
        }
    }
}
