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
