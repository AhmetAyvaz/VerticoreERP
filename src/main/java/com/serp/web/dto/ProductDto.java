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
    private String categoryCode;
    private BigDecimal maxStockLevel;
    private Long defaultWarehouseId;
    private String currency;
    private String secondaryUnit;
    private BigDecimal secondaryUnitMultiplier;
}
