package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CategoryDto {
    private Long id;
    private String name;
    /** bkz. GÖREV bölüm 1 (madde 45) - Numaratör {CATEGORY_CODE} dinamik tokeni icin, opsiyonel. */
    private String code;
    private Long parentId;
    private Boolean status;
    /** Salt-okunur: liste ekraninda "bu dugumun cocugu var mi" (silme/collapse davranisi icin). */
    private Boolean hasChildren;
    /** Salt-okunur: ID tabanli path'in insan-okur karsiligi, orn. "Gida > Mantar Ürünleri > Taze Mantar". */
    private String pathLabel;
}
