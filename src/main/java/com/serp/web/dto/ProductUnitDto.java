package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - ürün alternatif birimi. */
@Getter
@Setter
@NoArgsConstructor
public class ProductUnitDto {
    private Long id;
    private String unitCode;
    /** Birim (units.id); gönderilirse `unitCode` bundan türetilir. */
    private Long unitId;
    /** Salt-okunur: birimin adı/sembolü. */
    private String unitName;
    private String unitSymbol;
    /** 1 unitCode = baseMultiplier × ana birim. */
    private BigDecimal baseMultiplier;
    private Boolean isStockUnit;
    private Boolean isDefaultSalesUnit;
    private Boolean isPurchaseUnit;
    private String barcode;
    private Integer sortOrder;
}
