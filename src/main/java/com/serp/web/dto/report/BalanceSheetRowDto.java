package com.serp.web.dto.report;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * PHASE 5 (Muhasebe Altyapısı) — bkz. GÖREV §34-36 (Bilanço). Tek bir hesap satırı; {@code
 * amount} işaretlidir (Aktif bölümlerinde Borç-Alacak, Pasif bölümlerinde Alacak-Borç ile
 * hesaplanır — bkz. {@link com.serp.web.AccountingReportController#buildBalanceSheetSection}),
 * bu sayede düzenleyici/contra hesaplar (örn. 610 Satıştan İadeler) özel bir işlem
 * GEREKMEDEN otomatik olarak NEGATİF görünür (GÖREV §36).
 */
@Getter
@Setter
public class BalanceSheetRowDto {
    private String accountCode;
    private String accountName;
    /** 'SINIF' | 'ANA_HESAP' (bkz. `detailLevel` — Özet=SINIF, Detaylı=ANA_HESAP). */
    private String accountLevel;
    private BigDecimal amount;
    /** bkz. GÖREV §37-40 — yalnızca dinamik enjekte edilen 590/591 satırında true; gerçek bir
     * chart_of_accounts kaydına karşılık GELMEZ. */
    private boolean synthetic;
}
