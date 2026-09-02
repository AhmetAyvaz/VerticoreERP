package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" CRUD DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class ProductTypeDto {
    private Long id;
    /** Ürün kartındaki `products.product_type` ile eşleşen kod (boşsa server ad'dan türetir). */
    private String code;
    private String name;
    private String description;
    private Integer sortOrder;
    private Boolean status;
    /** Salt-okunur: HIZMET gibi çekirdek tipler (silinemez, kod değiştirilemez). */
    private Boolean isSystem;
    /** bkz. PROGRESS madde 125 bölüm 1 - "Hizmet Ürünü (Stok Takibi Yapılmaz)". */
    private Boolean isService;
    /** Salt-okunur: bu tipe bağlı en az bir ürün var mı (silme guard'ı UI ipucu). */
    private Boolean inUse;
}
