package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" CRUD DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class UnitDto {
    private Long id;
    private String code;
    private String name;
    private Integer sortOrder;
    private Boolean isActive;
    /** Salt-okunur: baseline (seed) birimler (silinemez, yalnızca pasife alınır). */
    private Boolean isSystem;
    /** Salt-okunur: bu birim en az bir üründe (Ana/İkincil/Alternatif) kullanılıyor mu - silme guard'ı UI ipucu. */
    private Boolean inUse;
}
