package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Muhasebe Hesap Tanımları ekranı satırı (rol kataloğu + şirketin atadığı hesap). */
@Getter
@Setter
@NoArgsConstructor
public class AccountRoleDto {
    private String roleKey;
    private String group;
    private String title;
    private String description;
    private String usedIn;
    /** Atanmış hesap kodu; null = TANIMSIZ. */
    private String accountCode;
    /** Salt-okunur: hesabın hesap planındaki adı (hesap planında yoksa null). */
    private String accountName;
    /** Atanmış hesap artık hesap planında yoksa true (uyarı gösterilir). */
    private Boolean accountMissingInChart;
}
