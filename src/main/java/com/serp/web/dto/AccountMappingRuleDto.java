package com.serp.web.dto;

import com.serp.domain.accounting.AccountMappingDimensionType;
import com.serp.domain.common.PartyType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "Hesap Eşleştirme Kuralları" Faz 1 - CRUD DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class AccountMappingRuleDto {
    private Long id;
    private PartyType partyType;
    private AccountMappingDimensionType dimensionType;
    private Long dimensionValueId;
    /** Salt-okunur: dimensionValueId'nin okunabilir adı (cari adı ya da grup adı). */
    private String dimensionValueLabel;
    private String targetAccountCode;
    /** Salt-okunur: hedef hesap kodunun hesap planındaki adı. */
    private String targetAccountName;
    private Boolean isActive;
}
