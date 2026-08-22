package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * PHASE 4 (Muhasebe Altyapısı) — bkz. GÖREV bölüm 28-33 (Mizan). Eski sürüm yalnızca tüm
 * zamanların tek bir `totalDebit`/`totalCredit`/`balance`sini taşıyordu (tarih/dönem ayrımı
 * yoktu); artık GÖREV §29'un istediği 6 sütunu (Açılış Borç/Alacak, Dönem Borç/Alacak,
 * Bakiye Borç/Alacak) ayrı ayrı taşır.
 */
@Getter
@Setter
@NoArgsConstructor
public class TrialBalanceRowDto {
    private String accountCode;
    private String accountName;
    private String accountType;
    /** bkz. PHASE 1 - "GRUP" | "SINIF" | "ANA_HESAP" | "ALT_HESAP". */
    private String accountLevel;
    /** bkz. PHASE 1 - "DEBIT" | "CREDIT". */
    private String normalBalance;

    private BigDecimal openingDebit = BigDecimal.ZERO;
    private BigDecimal openingCredit = BigDecimal.ZERO;
    private BigDecimal periodDebit = BigDecimal.ZERO;
    private BigDecimal periodCredit = BigDecimal.ZERO;
    private BigDecimal balanceDebit = BigDecimal.ZERO;
    private BigDecimal balanceCredit = BigDecimal.ZERO;

    /** bkz. GÖREV §33 - ters bakiye UYARISI (hesabın normal_balance'ına göre); tek başına
     * kaydı GEÇERSİZ SAYMAZ, yalnızca bilgilendirir. */
    private boolean reverseBalanceWarning;
}
