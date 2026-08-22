package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** PHASE 5 (Muhasebe Altyapısı) — bkz. GÖREV §35 (Bilanço ana bölümü, örn. "I. Dönen
 * Varlıklar"). {@code classCode} — {@link com.serp.domain.accounting.FinancialStatementClass}
 * adı. */
@Getter
@Setter
public class BalanceSheetSectionDto {
    private String classCode;
    private String title;
    private List<BalanceSheetRowDto> rows;
    private BigDecimal subtotal;
}
