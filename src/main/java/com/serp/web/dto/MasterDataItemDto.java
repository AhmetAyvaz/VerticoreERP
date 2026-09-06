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
    private Integer displayOrder;
}
