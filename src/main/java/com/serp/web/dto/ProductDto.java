package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ProductDto {
    private Long id;
    private Long companyId;
    private String stockCode;
    private String productName;
    private String productType;
    private String unit;
    private BigDecimal purchasePrice;
    private BigDecimal salesPrice;
    private BigDecimal purchaseVatRate;
    private BigDecimal salesVatRate;
    private BigDecimal criticalStockLevel;
    private BigDecimal currentStock;
    private String shelfLocationCode;
    private Boolean isActive;
    private String barcode;
    /** bkz. GÖREV bölüm 3 - eski `categoryCode` (serbest metin) yerine gerçek {@link com.serp.domain.inventory.Category} FK'i. */
    private Long categoryId;
    /** Salt-okunur (yalnizca yanitta doldurulur): kategorinin ID tabanli tam yolunun insan-okur karsiligi, orn. "Gida > Mantar Urunleri". */
    private String categoryPathLabel;
    private BigDecimal maxStockLevel;
    private Long defaultWarehouseId;
    private String currency;
    private String secondaryUnit;
    private BigDecimal secondaryUnitMultiplier;
}
