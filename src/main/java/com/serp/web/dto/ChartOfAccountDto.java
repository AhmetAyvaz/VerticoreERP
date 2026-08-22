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

    /** bkz. PHASE 2 (Muhasebe Altyapısı) - GÖREV bölüm 16: salt-okunur, sunucu tarafında
     * hesabın KENDİSİ VE TÜM ATALARININ (parent_code zinciri) is_active olup olmadığına göre
     * hesaplanır. `isActive` (bkz. yukarı) HER ZAMAN yalnızca bu hesabın KENDİ değerini
     * taşır ve parent yeniden aktif edildiğinde geri getirilebilmesi için ASLA otomatik
     * değiştirilmez - bkz. GÖREV bölüm 16 "Parent tekrar aktif edilirse child'ların önceki
     * durumları korunmalıdır". */
    private Boolean effectiveActive;
    /** bkz. GÖREV bölüm 15 - silme guard'ının nedenini frontend'de açıklamak için, salt-okunur. */
    private Boolean hasChildren;
    private Boolean isDeletable;
}
