package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. ProductBarcode entity (GÖREV bölüm 2-3, madde 45). */
@Getter
@Setter
@NoArgsConstructor
public class ProductBarcodeDto {
    private Long id;
    private String barcode;
    private String sourceType;
    private String description;
    private Boolean isPrimary;
}
