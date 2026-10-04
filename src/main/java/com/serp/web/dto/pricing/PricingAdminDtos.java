package com.serp.web.dto.pricing;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 126 FAZ 4 - Fiyat Listesi / Cari Anlaşma yönetim DTO'ları (spec §9). */
public final class PricingAdminDtos {

    private PricingAdminDtos() {}

    @Getter
    @Setter
    @NoArgsConstructor
    public static class PriceListDto {
        private Long id;
        private String code;
        private String name;
        private String priceType;   // SALES | PURCHASE
        private String currency;
        private LocalDateTime validFrom;
        private LocalDateTime validTo;
        private String status;      // DRAFT | ACTIVE | PASSIVE | EXPIRED
        private Integer priority;
        private Boolean isDefault;
        /** bkz. PROGRESS madde 158 F3 (spec §3 S3) - sabit kur kilidi (NULL = günlük kur). */
        private BigDecimal fixedExchangeRate;
        /** bkz. PROGRESS madde 158 F4 (spec §3 S6) - liste fiyatları KDV dahil mi? */
        private Boolean vatIncluded;
        private Integer itemCount;  // salt-okunur
        private List<PriceListItemDto> items = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class PriceListItemDto {
        private Long id;
        private Long productId;
        private String productName;   // salt-okunur
        private String stockCode;     // salt-okunur
        private String unit;
        private BigDecimal minimumQuantity;
        private BigDecimal maximumQuantity;
        private BigDecimal unitPrice;
        private String currency;
        /** bkz. PROGRESS madde 158 F6 (spec §3 S9) - açık 0 fiyat = bedelsiz/FOC (uyarı by-pass). */
        private Boolean isFoc;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class AgreementDto {
        private Long id;
        private String agreementNo;
        private Integer version;
        private String partyType;   // CUSTOMER | SUPPLIER
        private Long partyId;
        private String partyName;   // salt-okunur
        private Long priceListId;
        private String priceListName; // salt-okunur
        private String currency;
        private LocalDateTime validFrom;
        private LocalDateTime validTo;
        private Integer priority;
        private String status;
        private String notes;
        /** bkz. PROGRESS madde 158 F4 (spec §3 S6) - FIXED_PRICE kural değerleri KDV dahil mi? */
        private Boolean vatIncluded;
        private Long approvedBy;
        private LocalDateTime approvedAt;
        private List<AgreementRuleDto> rules = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class AgreementRuleDto {
        private Long id;
        private String scopeType;   // ALL_PRODUCTS | CATEGORY | PRODUCT_GROUP | PRODUCT
        private Long scopeId;
        private String scopeLabel;  // salt-okunur
        private String ruleType;    // FIXED_PRICE | DISCOUNT_PERCENT | DISCOUNT_AMOUNT | QUANTITY_TIER | PROMOTIONAL_FREE
        private BigDecimal minimumQuantity;
        private BigDecimal maximumQuantity;
        private String tierEvaluationScope; // LINE_LEVEL | DOCUMENT_LEVEL
        private BigDecimal value;
        private String currency;
        private Integer calculationOrder;
        private Boolean isActive;
        private String validChannels; // bkz. Faz S / S1c - yalnız ticari kısıt kuralları
    }

    /** spec §9 - POST /api/v1/pricing/batch-update : fiyat listesinde toplu zam/iskonto/kur. */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class BatchUpdateRequest {
        private Long priceListId;
        /** INCREASE_PERCENT | DECREASE_PERCENT | SET_FROM_PRODUCT_CARD | CONVERT_CURRENCY */
        private String operation;
        private BigDecimal percent;
        /** CONVERT_CURRENCY için hedef para birimi. */
        private String targetCurrency;
        /** null/boş = tüm satırlar; doluysa yalnızca bu ürünler. */
        private List<Long> productIds;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class BatchUpdateResult {
        private int updatedCount;
        private String message;

        public BatchUpdateResult(int updatedCount, String message) {
            this.updatedCount = updatedCount;
            this.message = message;
        }
    }

    /** bkz. PROGRESS madde 126 FAZ 6 (spec §7) - manuel fiyat override iz kaydı (salt-okunur). */
    // ── Kampanya (bkz. PROGRESS madde 143) ─────────────────────────────────

    @Getter
    @Setter
    @NoArgsConstructor
    public static class CampaignDto {
        private Long id;
        private String code;
        private String name;
        private String campaignType; // PERCENTAGE | AMOUNT | TIERED | PROMOTION | BASKET
        private LocalDateTime startDate;
        private LocalDateTime endDate;
        private Integer priority;
        private Boolean isStackable;
        private Boolean isActive;
        private Integer maxUsageLimit;
        private Integer currentUsageCount; // salt-okunur
        private String validChannels; // bkz. Faz S / S1d - virgülle ayrık; boş = tüm kanallar
        private String couponCode;    // bkz. Faz S / S1d - dolu = yalnız kodla uygulanır
        private List<CampaignConditionDto> conditions = new ArrayList<>();
        private List<CampaignRewardDto> rewards = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class CampaignConditionDto {
        private Long id;
        private BigDecimal minAmount;
        private BigDecimal minQuantity;
        private Long targetCustomerGroupId;
        private String targetCustomerGroupName; // salt-okunur
        private Long targetCategoryId;
        private String targetCategoryName; // salt-okunur
        private Long targetProductId;
        private String targetProductName; // salt-okunur
        /** bkz. UI/UX Yeniden Tasarım Paketi madde 8 - Hedef Tipi "Müşteri" (belirli TEK müşteri). */
        private Long targetCustomerId;
        private String targetCustomerName; // salt-okunur
        /** bkz. madde 8 - Değerlendirme Tipi "Sepete Başka Ürün Eklenince Tetiklenen". */
        private Boolean triggerByOtherLine;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class CampaignRewardDto {
        private Long id;
        private BigDecimal discountRate;
        private BigDecimal discountAmount;
        private Long giftProductId;
        private String giftProductName; // salt-okunur
        private BigDecimal giftQuantity;
    }

    /** bkz. PROGRESS madde 143 FAZ 3 - "Canlı Simülatör Panel": kaydetmeden bir kampanya taslağını
     * belirli bir Cari + Ürün + miktar + birim fiyata karşı test eder. */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class CampaignSimulationRequest {
        private CampaignDto campaign;
        private Long customerId;
        /** bkz. UI/UX Yeniden Tasarım Paketi madde 8 - eski TEK ürünlü alanlar (geriye dönük
         * uyumluluk için korunur); yeni Canlı Simülatör "sepet" (çoklu satır) gönderir - bkz. {@code lines}. */
        private Long productId;
        private BigDecimal quantity;
        private BigDecimal unitPrice; // boşsa ürün satış fiyatı
        /** bkz. madde 8 - çoklu satır "sepet" simülasyonu (doluysa productId/quantity/unitPrice'tan
         * ÖNCELİKLİDİR) - "Sepete Başka Ürün Eklenince Tetiklenen" kampanyaları gerçekçi test etmek
         * için birden fazla ürün satırı gerekir. */
        private List<CampaignSimulationLineDto> lines;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class CampaignSimulationLineDto {
        private Long productId;
        private BigDecimal quantity;
        private BigDecimal unitPrice; // boşsa ürün satış fiyatı
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class CampaignSimulationLineResult {
        private Long productId;
        private String productName;
        private BigDecimal quantity;
        private boolean matched;
        private BigDecimal basePrice;
        private BigDecimal finalPrice;
        private BigDecimal unitDiscount;
        private BigDecimal lineDiscount;
        private String giftProductName;
        private BigDecimal giftQuantity;
        private List<String> messages = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class CampaignSimulationResult {
        private boolean matched;
        private BigDecimal basePrice;
        private BigDecimal finalPrice;
        private BigDecimal unitDiscount;
        private BigDecimal lineDiscount;
        private String giftProductName;
        private BigDecimal giftQuantity;
        private List<String> messages = new ArrayList<>();
        /** bkz. madde 8 - çoklu satır sonuçları; yukarıdaki tekil alanlar geriye dönük uyumluluk
         * için İLK satırın sonucunu yansıtır. */
        private List<CampaignSimulationLineResult> lines = new ArrayList<>();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class PricingAuditLogDto {
        private Long id;
        private String documentType;
        private Long documentId;
        private Long lineId;
        private Long userId;
        private String userName;
        private BigDecimal originalPrice;
        private BigDecimal overriddenPrice;
        private String reason;
        private LocalDateTime createdAt;
    }
}
