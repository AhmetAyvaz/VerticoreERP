package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class MasterDataItemDto {
    private Long id;
    private String category;
    private String code;
    private String name;
    private String extraText;
    private Boolean isActive;
    private Boolean isSystemCurrency;
    /** true ise kod (ve fiilen kategori) değiştirilemez/silinemez - kod, kod içinde (Fatura/Ödeme
     * Tipi gibi) doğrudan karşılaştırılıyor demektir. Yalnızca Ad ve Aktif/Pasif düzenlenebilir. */
    private Boolean isSystem;
    private Integer displayOrder;
}
