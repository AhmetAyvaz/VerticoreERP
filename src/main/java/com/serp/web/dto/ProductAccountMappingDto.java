package com.serp.web.dto;

import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" CRUD DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class ProductAccountMappingDto {
    private Long id;
    private ProductAccountMappingDimensionType dimensionType;
    private Long dimensionValueId;
    /** Salt-okunur: dimensionValueId'nin okunabilir adı (ürün adı ya da kategori adı). */
    private String dimensionValueLabel;
    /** "600" (Satış Geliri) / "621" (STMM Gider) / "153" (Stok). */
    private String baseCode;
    private String targetAccountCode;
    /** Salt-okunur: hedef hesap kodunun hesap planındaki adı. */
    private String targetAccountName;
    private Boolean isActive;
}
