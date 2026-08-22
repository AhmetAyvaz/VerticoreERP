package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** PHASE 6 (Muhasebe Altyapısı) — bkz. GÖREV §42-45 (Gelir Tablosu waterfall). {@code code} —
 * TDHP standart 2 haneli SINIF öneki (örn. "60") ya da bu projenin sadeleştirilmiş Grup 7
 * ("Giderler") kalemi için "7"; ARA TOPLAM satırlarında (örn. "Brüt Satış Kârı/Zararı") null
 * olur — {@code subtotal=true} ile ayırt edilir (frontend'de KALIN gösterilir). */
@Getter
@Setter
public class IncomeStatementLineDto {
    private String code;
    private String label;
    private BigDecimal amount;
    private boolean subtotal;
}
