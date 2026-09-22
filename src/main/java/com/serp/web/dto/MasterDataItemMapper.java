package com.serp.web.dto;

import com.serp.domain.parameter.MasterDataItem;

public final class MasterDataItemMapper {

    private MasterDataItemMapper() {}

    public static MasterDataItemDto toDto(MasterDataItem m) {
        MasterDataItemDto dto = new MasterDataItemDto();
        dto.setId(m.getId());
        dto.setCategory(m.getCategory());
        dto.setCode(m.getCode());
        dto.setName(m.getName());
        dto.setExtraText(m.getExtraText());
        dto.setIsActive(m.getIsActive());
        dto.setIsSystemCurrency(m.getIsSystemCurrency());
        // CURRENCY kategorisinde TRY zaten isSystemCurrency ile korunuyor; jenerik "kod
        // değiştirilemez/silinemez" göstergesi (bkz. MasterDataController) ikisini birleştirir.
        dto.setIsSystem(Boolean.TRUE.equals(m.getIsSystem()) || Boolean.TRUE.equals(m.getIsSystemCurrency()));
        dto.setDisplayOrder(m.getDisplayOrder());
        return dto;
    }
}
