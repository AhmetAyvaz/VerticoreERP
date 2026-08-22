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
    /** bkz. GÖREV bölüm 1 (madde 47) - "GRUP" | "SINIF" | "ANA_HESAP" | "ALT_HESAP". */
    private String accountLevel;
    private Boolean isActive;

    /** bkz. PHASE 1 (Muhasebe Altyapısı) - "DEBIT" | "CREDIT". */
    private String normalBalance;
    /** bkz. PHASE 1 - "DONEN_VARLIK" | "DURAN_VARLIK" | "KV_YABANCI_KAYNAK" |
     * "UV_YABANCI_KAYNAK" | "OZKAYNAK" | null (Gelir Tablosu hesabı). */
    private String financialStatementClass;
    private Boolean isSelectable;
}
