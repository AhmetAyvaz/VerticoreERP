package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** PHASE 4 (Muhasebe Altyapısı) — bkz. GÖREV bölüm 32 (Mizan Denklik) - satır listesinin
 * YANINDA genel toplamları ve denklik durumunu da taşır, frontend'in KIRMIZI VALIDATION
 * BANNER'ı için tek bir kaynak-of-truth. */
@Getter
@Setter
@NoArgsConstructor
public class TrialBalanceResponseDto {
    private List<TrialBalanceRowDto> rows = new ArrayList<>();
    private BigDecimal totalOpeningDebit = BigDecimal.ZERO;
    private BigDecimal totalOpeningCredit = BigDecimal.ZERO;
    private BigDecimal totalPeriodDebit = BigDecimal.ZERO;
    private BigDecimal totalPeriodCredit = BigDecimal.ZERO;
    private BigDecimal totalBalanceDebit = BigDecimal.ZERO;
    private BigDecimal totalBalanceCredit = BigDecimal.ZERO;
    private boolean balanced;
}
