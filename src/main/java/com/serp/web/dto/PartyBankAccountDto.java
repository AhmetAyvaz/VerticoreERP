package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PartyBankAccount entity (master prompt bölüm 6). */
@Getter
@Setter
@NoArgsConstructor
public class PartyBankAccountDto {
    private Long id;
    private String bankName;
    private String branchCode;
    private String iban;
    private String accountHolderName;
    private String currency;
    private String swiftBic;
    private Boolean isDefault;
}
