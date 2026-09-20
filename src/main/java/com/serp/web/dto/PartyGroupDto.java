package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class PartyGroupDto {
    private Long id;
    /** Salt-okunur: otomatik üretilen Grup No (istekte gönderilse bile yok sayılır). */
    private String groupNo;
    private String name;
    /** NULL = Ana Grup. */
    private Long parentId;
    /** Yalnizca DTO seviyesinde, formun "Ana Grup Mu?" checkbox'ini dogrudan yansitir (bkz. GÖREV bölüm 2.B.1). */
    private Boolean isMainGroup;
    /** Salt-okunur (yalnizca yanitta doldurulur): ust grubun adi, liste ekraninda gosterim icin. */
    private String parentName;
}
