package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class ChartOfAccountDto {
    private Long id;
    private String accountCode;
    private String accountName;
    private String parentCode;
    private String accountType;
    private Boolean isActive;
}
