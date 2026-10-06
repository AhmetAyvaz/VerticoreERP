package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. Faz S / S2b - vitrin kaydı. {@code status}: kurum yalnız DRAFT/TEST yazabilir; LIVE/SUSPENDED salt-okunur (platform yönetir). */
@Getter
@Setter
@NoArgsConstructor
public class StorefrontDto {
    private Long id;
    private String code;
    private String name;
    private String storefrontType; // B2B | B2C
    private String status;
    private String domain;
    private String tempAddress;
    private Long returnWarehouseId;
    /** Salt-okunur: vitrinin açılış adresi (alan adı → https, yoksa geçici adres → http). */
    private String publicUrl;
    private Long warehouseId;
    private Long paymentIntegrationId;
    private Long customerGroupId;
    private Long priceListId;
    private Long paymentTermId;
    private BigDecimal defaultRiskLimit;
    private Boolean showPrices;
    private String stockDisplay;       // NONE | STATUS | QUANTITY
    private String outOfStockAction;   // CLOSE_SALE | HIDE | PREORDER
    private Integer preorderLeadDays;
    private String vatDisplay;         // INCLUDED | EXCLUDED
    private String orderApproval;      // AUTO | MANUAL (yalnız B2B)
    private String checkoutMode;       // ORDER | QUOTE (yalnız B2B)
    private Integer cartRetentionDays;
    private BigDecimal freeShippingThreshold;
    private java.util.List<com.serp.service.StoreShippingService.Rate> shippingRates;
    private Boolean requireDealerTotp;
    private String invoiceMoment; // NONE | ON_SHIPMENT
    private java.util.List<Long> transferAccountIds;
    private String ga4Id;
    private String gtmId;
    private String pixelId;
    private String logoDataUri;
    private String primaryColor;
    private String secondaryColor;
    private String fontKey;
    private String googleClientId; // boş = Google ile giriş kapalı
    private Long version;
    private LocalDateTime createdAt;
}
